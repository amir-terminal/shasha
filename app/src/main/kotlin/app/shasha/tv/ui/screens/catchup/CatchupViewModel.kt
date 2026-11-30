package app.shasha.tv.ui.screens.catchup

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.shasha.core.service.CatchupRules
import app.shasha.core.service.GuideGrid
import app.shasha.core.service.ReplayState
import app.shasha.tv.R
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.ProgrammeKey
import app.shasha.tv.data.ReplayRepository
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ProgrammeEntity
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.playback.PlayMode
import app.shasha.tv.playback.PlayerController
import app.shasha.tv.ui.navigation.CatchupRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/** A day button (04-03): local midnight and whether the archive reaches it. */
data class CatchupDay(val startMs: Long, val enabled: Boolean)

data class CatchupUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val channels: List<LiveChannel> = emptyList(),
    val channel: LiveChannel? = null,
    val days: List<CatchupDay> = emptyList(),
    val day: Int = 0,
    val programmes: List<ProgrammeEntity> = emptyList(),
    /** The programme row to focus after the list changes; bumped with [listVersion]. */
    val focusStart: Long? = null,
    val listVersion: Int = 0,
)

/** A programme row as shown, with its replay state. */
data class CatchupRow(val programme: ProgrammeEntity, val state: ReplayState, val progress: Float?)

sealed interface CatchupEvent {
    data class Message(val text: Int) : CatchupEvent
    data class OpenLive(val key: String) : CatchupEvent
    data class OpenReplay(val key: String, val startMs: Long) : CatchupEvent
}

/** 04-03 Catch-up: channels with an archive, a day strip and that day's programmes. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CatchupViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val live: LiveRepository,
    private val liveSession: LiveSession,
    private val replays: ReplayRepository,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
    val player: PlayerController,
    settings: SettingsRepo,
) : ViewModel() {
    private val startKey = handle.toRoute<CatchupRoute>().channelKey

    private val _state = MutableStateFlow(CatchupUiState())
    val state: StateFlow<CatchupUiState> = _state.asStateFlow()

    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val clock: StateFlow<ClockFormat> = settings.settings.map { it.clock }.stateIn(viewModelScope, SharingStarted.Eagerly, ClockFormat.AUTO)

    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()

    val saved: StateFlow<Set<ProgrammeKey>> = profile.flatMapLatest { replays.saved(it?.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Programmes of the chosen day with their states (progress comes from Room and updates live). */
    val rows: StateFlow<List<CatchupRow>> = combine(_state, profile, _now) { s, p, now -> Triple(s, p, now) }
        .flatMapLatest { (s, p, now) ->
            val c = s.channel
            val day = s.days.getOrNull(s.day)
            if (c == null || day == null) flowOf(emptyList())
            else replays.progress(p?.id, c.key, day.startMs, nextDay(day.startMs)).map { progress ->
                s.programmes.map { prog ->
                    val share = progress[prog.startMs]
                    CatchupRow(prog, CatchupRules.state(prog.startMs, prog.stopMs, now, c.catchupDays, prog.hasArchive, share), share)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _events = Channel<CatchupEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var selectJob: Job? = null
    private val zone: ZoneId get() = ZoneId.systemDefault()

    init {
        viewModelScope.launch {
            profileSession.activeId.first()?.let { id -> profile.first { it?.id == id } }
            load()
        }
        viewModelScope.launch { live.indexer.version.drop(1).collect { load() } }
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                _now.value = System.currentTimeMillis()
            }
        }
    }

    fun retry() = viewModelScope.launch { load() }

    private suspend fun load() {
        runCatching {
            val channels = live.withArchive(profile.value)
            val keep = _state.value.channel?.key ?: startKey ?: liveSession.focusKey
            val channel = channels.firstOrNull { it.key == keep } ?: channels.firstOrNull()
            _state.update { it.copy(loading = false, error = false, channels = channels) }
            if (channel != null) showChannel(channel, keepDay = false) else _state.update { it.copy(channel = null, programmes = emptyList()) }
        }.onFailure { _state.update { it.copy(loading = false, error = true) } }
    }

    private fun dayStart(t: Long): Long = Instant.ofEpochMilli(t).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    private fun nextDay(start: Long): Long = dayStart(start + GuideGrid.DAY_MS + GuideGrid.DAY_MS / 2)

    private suspend fun showChannel(c: LiveChannel, keepDay: Boolean) {
        val now = System.currentTimeMillis()
        _now.value = now
        val days = CatchupRules.dayStrip(now, c.catchupDays, DAYS, ::dayStart).map { CatchupDay(it.first, it.second) }
        val old = _state.value
        val day = if (keepDay) old.days.getOrNull(old.day)?.startMs?.let { d -> days.indexOfFirst { it.startMs == d } }?.takeIf { it >= 0 && days[it].enabled } else null
        _state.update { it.copy(channel = c, days = days) }
        showDay(day ?: days.lastIndex)
    }

    private suspend fun showDay(index: Int) {
        val s = _state.value
        val c = s.channel ?: return
        val day = s.days.getOrNull(index) ?: return
        val from = day.startMs
        val to = nextDay(from)
        val list = c.epgId?.let { id -> live.programmes(listOf(id), from, to)[id] }.orEmpty().filter { it.startMs in from until to }
        val now = System.currentTimeMillis()
        // Focus: the latest show that can be replayed on today, else the first one.
        val focus = list.lastOrNull { it.stopMs <= now }?.startMs ?: list.firstOrNull()?.startMs
        _state.update { it.copy(day = index, programmes = list, focusStart = focus, listVersion = it.listVersion + 1) }
    }

    /** A channel row got focus: follow it after a short pause (scrolling past rows doesn't load each). */
    fun focusChannel(c: LiveChannel) {
        if (c.key == _state.value.channel?.key) return
        selectJob?.cancel()
        selectJob = viewModelScope.launch {
            delay(FOLLOW_MS)
            showChannel(c, keepDay = true)
        }
    }

    /** CH ±: previous / next channel with an archive. */
    fun changeChannel(dir: Int) {
        val s = _state.value
        if (s.channels.size < 2) return
        val i = s.channels.indexOfFirst { it.key == s.channel?.key }.coerceAtLeast(0)
        val c = s.channels[Math.floorMod(i + dir, s.channels.size)]
        selectJob?.cancel()
        selectJob = viewModelScope.launch { showChannel(c, keepDay = true) }
    }

    fun selectDay(index: Int) {
        val s = _state.value
        if (index == s.day || s.days.getOrNull(index)?.enabled != true) return
        selectJob?.cancel()
        selectJob = viewModelScope.launch { showDay(index) }
    }

    /** ◀▶ / L1 R1 from the list: the day before or after (only days inside the archive). */
    fun stepDay(dir: Int) {
        val s = _state.value
        var i = s.day + dir
        while (i in s.days.indices && !s.days[i].enabled) i += dir
        if (i in s.days.indices) selectDay(i)
    }

    fun play(row: CatchupRow) {
        val c = _state.value.channel ?: return
        val p = row.programme
        when (row.state) {
            ReplayState.ON_NOW -> {
                liveSession.focusKey = c.key
                player.play(c, PlayMode.FULL)
                _events.trySend(CatchupEvent.OpenLive(c.key))
            }
            ReplayState.REPLAY, ReplayState.WATCHED, ReplayState.PARTLY_WATCHED -> {
                liveSession.focusKey = c.key
                _events.trySend(CatchupEvent.OpenReplay(c.key, p.startMs))
            }
            ReplayState.LATER -> _events.trySend(CatchupEvent.Message(R.string.guide_remind_future_only))
            ReplayState.NOT_AVAILABLE -> _events.trySend(CatchupEvent.Message(R.string.guide_no_replay))
        }
    }

    /** Replays the programme on now from its start (archive permitting). */
    fun playFromStart(row: CatchupRow) {
        val c = _state.value.channel ?: return
        if (!CatchupRules.canReplay(row.programme.startMs, System.currentTimeMillis(), c.catchupDays, row.programme.hasArchive)) {
            _events.trySend(CatchupEvent.Message(R.string.guide_no_replay))
            return
        }
        _events.trySend(CatchupEvent.OpenReplay(c.key, row.programme.startMs))
    }

    /** Blue: add to or remove from My list (past programmes). */
    fun toggleSaved(row: CatchupRow) {
        val c = _state.value.channel ?: return
        val pid = profile.value?.id ?: return
        val on = ProgrammeKey(c.key, row.programme.startMs) !in saved.value
        viewModelScope.launch {
            replays.setSaved(pid, c, row.programme, on)
            _events.send(CatchupEvent.Message(if (on) R.string.catchup_saved else R.string.catchup_unsaved))
        }
    }

    private companion object {
        const val DAYS = 7
        const val FOLLOW_MS = 300L
    }
}
