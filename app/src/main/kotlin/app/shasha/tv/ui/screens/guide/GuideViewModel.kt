package app.shasha.tv.ui.screens.guide

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.service.CatchupRules
import app.shasha.core.service.GuideGrid
import app.shasha.tv.R
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.LiveSort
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
import app.shasha.tv.ui.theme.ShashaMotion
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the grid shows. Rows are channels; [firstRow] is the top visible one. */
data class GuideUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val sourceCount: Int = 0,
    val groups: List<LiveGroup> = emptyList(),
    val group: LiveGroup? = null,
    val channels: List<LiveChannel> = emptyList(),
    val focus: GuideGrid.Focus = GuideGrid.Focus(0, 0, 0),
    val firstRow: Int = 0,
    /** Programmes per guide channel id for the loaded window. */
    val programmes: Map<String, List<ProgrammeEntity>> = emptyMap(),
)

/** The focused block: a programme, or a gap without guide data. */
data class GuideSelection(val channel: LiveChannel, val block: GuideGrid.Block<ProgrammeEntity>)

sealed interface GuideEvent {
    data class Message(val text: Int) : GuideEvent
    data class OpenLive(val key: String) : GuideEvent
    data class OpenReplay(val key: String, val startMs: Long) : GuideEvent
    data class OpenCatchup(val key: String) : GuideEvent
}

/** 04-02 TV guide. Focus is kept here (row + time), so the grid is one focusable item however big the guide is. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GuideViewModel @Inject constructor(
    private val live: LiveRepository,
    private val liveSession: LiveSession,
    private val replays: ReplayRepository,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
    val player: PlayerController,
    settings: SettingsRepo,
) : ViewModel() {
    private val _state = MutableStateFlow(GuideUiState())
    val state: StateFlow<GuideUiState> = _state.asStateFlow()

    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val reminders: StateFlow<Set<ProgrammeKey>> = profile.flatMapLatest { replays.reminders(it?.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val clock: StateFlow<ClockFormat> = settings.settings.map { it.clock }.stateIn(viewModelScope, SharingStarted.Eagerly, ClockFormat.AUTO)
    val playback = player.state

    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()

    private val _events = Channel<GuideEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** Width of the grid in time; set by the screen from its size. */
    private var visibleMs = 5 * GuideGrid.SLOT_MS
    private var loaded: Loaded? = null
    private var loadJob: Job? = null
    private var previewJob: Job? = null
    private var previewKey: String? = null

    private data class Loaded(val rowFrom: Int, val rowTo: Int, val fromMs: Long, val toMs: Long, val ids: Set<String>)

    init {
        viewModelScope.launch {
            profileSession.activeId.first()?.let { id -> profile.first { it?.id == id } }
            load(first = true)
        }
        viewModelScope.launch { live.indexer.version.drop(1).collect { loaded = null; load(first = false) } }
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                _now.value = System.currentTimeMillis()
            }
        }
    }

    val minMs: Long get() = _now.value - CATCHUP_DAYS * GuideGrid.DAY_MS
    val maxMs: Long get() = _now.value + GUIDE_DAYS * GuideGrid.DAY_MS

    fun retry() = viewModelScope.launch { load(first = false) }

    private suspend fun load(first: Boolean) {
        runCatching {
            val p = profile.value
            val groups = live.groups(p).filter { it.count > 0 }.map { it.group }
            val wanted = _state.value.group ?: liveSession.group(p?.id)
            val group = wanted?.takeIf { it in groups } ?: groups.firstOrNull { it != LiveGroup.Favourites } ?: groups.firstOrNull()
            _state.update { it.copy(loading = false, error = false, groups = groups, sourceCount = live.sourceCount()) }
            if (group == null) {
                _state.update { it.copy(group = null, channels = emptyList()) }
                return
            }
            val focusKey = if (first) liveSession.focusKey else _state.value.channels.getOrNull(_state.value.focus.row)?.key
            show(group, focusKey, resetTime = first)
        }.onFailure { _state.update { it.copy(loading = false, error = true) } }
    }

    private suspend fun show(group: LiveGroup, focusKey: String?, resetTime: Boolean) {
        val p = profile.value
        liveSession.setGroup(p?.id, group)
        val channels = live.channels(group, p, LiveSort.NUMBER)
        val row = channels.indexOfFirst { it.key == focusKey }.coerceAtLeast(0)
        val now = System.currentTimeMillis()
        _now.value = now
        _state.update { s ->
            val focus = if (resetTime || s.focus.viewStartMs == 0L) GuideGrid.now(GuideGrid.Focus(row, now, 0), now, minMs) else s.focus.copy(row = row)
            s.copy(group = group, channels = channels, focus = focus, firstRow = firstRowFor(row, 0, channels.size))
        }
        loaded = null
        ensureLoaded()
        schedulePreview()
    }

    fun setVisibleMs(ms: Long) {
        if (ms <= 0 || ms == visibleMs) return
        visibleMs = ms
        ensureLoaded()
    }

    // ---- selection

    fun rowBlocks(channel: LiveChannel, programmes: Map<String, List<ProgrammeEntity>>, fromMs: Long, toMs: Long): List<GuideGrid.Block<ProgrammeEntity>> {
        val list = channel.epgId?.let { programmes[it] }.orEmpty()
        return GuideGrid.row(list.map { Triple(it.startMs, it.stopMs, it) }, fromMs, toMs)
    }

    private fun navRow(s: GuideUiState): List<GuideGrid.Block<ProgrammeEntity>> {
        val c = s.channels.getOrNull(s.focus.row) ?: return emptyList()
        val from = maxOf(GuideGrid.floorSlot(minMs), s.focus.viewStartMs - NAV_MARGIN_MS)
        val to = minOf(maxMs, s.focus.viewStartMs + visibleMs + NAV_MARGIN_MS)
        return rowBlocks(c, s.programmes, from, to)
    }

    fun selection(s: GuideUiState = _state.value): GuideSelection? {
        val c = s.channels.getOrNull(s.focus.row) ?: return null
        val row = navRow(s)
        val i = GuideGrid.at(row, s.focus.anchorMs)
        return row.getOrNull(i)?.let { GuideSelection(c, it) }
    }

    // ---- remote

    /** ◀ / ▶ in screen terms already turned into time direction by the screen (RTL mirrors). */
    fun horizontal(dir: Int): Boolean {
        val s = _state.value
        val next = GuideGrid.horizontal(navRow(s), s.focus, dir, visibleMs, minMs, maxMs) ?: return false
        setFocus(next)
        return true
    }

    fun vertical(dir: Int): Boolean {
        val s = _state.value
        val next = GuideGrid.vertical(s.focus, dir, s.channels.size) ?: return false
        setFocus(next)
        return true
    }

    fun page(dir: Int) {
        val s = _state.value
        if (s.channels.isEmpty()) return
        val row = (s.focus.row + dir * ROWS).coerceIn(0, s.channels.lastIndex)
        setFocus(s.focus.copy(row = row))
    }

    fun jumpToNow() {
        _now.value = System.currentTimeMillis()
        setFocus(GuideGrid.now(_state.value.focus, _now.value, minMs))
    }

    /** CH ±: ±24 hours. */
    fun day(dir: Int) {
        val next = GuideGrid.day(_state.value.focus, dir, minMs, maxMs)
        if (next == null) _events.trySend(GuideEvent.Message(if (dir > 0) R.string.guide_end_of_guide else R.string.guide_start_of_guide))
        else setFocus(next)
    }

    /**
     * Next (+1) or previous (−1) group. [wrap] = false stops at the ends and returns false there, so
     * ◀ on the first group can move on to the rail.
     */
    fun changeGroup(dir: Int, wrap: Boolean = true): Boolean {
        val s = _state.value
        if (s.groups.size < 2) return false
        val i = s.groups.indexOf(s.group).coerceAtLeast(0)
        val j = if (wrap) Math.floorMod(i + dir, s.groups.size) else i + dir
        val g = s.groups.getOrNull(j) ?: return false
        viewModelScope.launch { show(g, null, resetTime = false) }
        return true
    }

    private fun setFocus(f: GuideGrid.Focus) {
        val before = _state.value.focus.row
        _state.update { it.copy(focus = f, firstRow = firstRowFor(f.row, it.firstRow, it.channels.size)) }
        ensureLoaded()
        if (f.row != before) schedulePreview()
    }

    private fun firstRowFor(row: Int, current: Int, size: Int): Int {
        val maxFirst = (size - ROWS).coerceAtLeast(0)
        val first = when {
            row < current -> row
            row >= current + ROWS -> row - ROWS + 1
            else -> current
        }
        return first.coerceIn(0, maxFirst)
    }

    // ---- actions

    /** OK on the grid or Watch: on now → full screen, past with archive → replay, future → reminder. */
    fun activate() {
        val sel = selection() ?: return
        val now = System.currentTimeMillis()
        val b = sel.block
        val p = b.item
        when {
            p == null || (p.startMs <= now && p.stopMs > now) -> openLive(sel.channel)
            p.stopMs <= now -> replay(sel)
            else -> toggleReminder()
        }
    }

    fun openLive(c: LiveChannel) {
        val s = _state.value
        liveSession.list = s.channels
        liveSession.listGroup = s.group
        liveSession.focusKey = c.key
        player.play(c, PlayMode.FULL)
        _events.trySend(GuideEvent.OpenLive(c.key))
    }

    fun replay(sel: GuideSelection? = selection()) {
        val p = sel?.block?.item ?: return
        if (!CatchupRules.canReplay(p.startMs, System.currentTimeMillis(), sel.channel.catchupDays, p.hasArchive)) {
            _events.trySend(GuideEvent.Message(R.string.guide_no_replay))
            return
        }
        liveSession.focusKey = sel.channel.key
        _events.trySend(GuideEvent.OpenReplay(sel.channel.key, p.startMs))
    }

    fun openCatchup() {
        val c = selection()?.channel ?: return
        liveSession.focusKey = c.key
        _events.trySend(GuideEvent.OpenCatchup(c.key))
    }

    /** Blue: reminders are for programmes that haven't started. */
    fun toggleReminder() {
        val sel = selection() ?: return
        val p = sel.block.item
        val pid = profile.value?.id ?: return
        if (p == null || p.startMs <= System.currentTimeMillis()) {
            _events.trySend(GuideEvent.Message(R.string.guide_remind_future_only))
            return
        }
        val on = ProgrammeKey(sel.channel.key, p.startMs) !in reminders.value
        viewModelScope.launch {
            replays.toggleReminder(pid, sel.channel, p, on)
            _events.send(GuideEvent.Message(if (on) R.string.guide_reminder_set else R.string.guide_reminder_removed))
        }
    }

    // ---- preview and loading

    /** Screen came back (from the player): the muted preview of the focused channel again. */
    fun resume() {
        previewKey = null
        _now.value = System.currentTimeMillis()
        schedulePreview()
    }

    private fun schedulePreview() {
        val c = _state.value.channels.getOrNull(_state.value.focus.row) ?: return
        if (c.key == previewKey) return
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(ShashaMotion.PreviewDebounceMs.toLong())
            previewKey = c.key
            player.play(c, PlayMode.PREVIEW)
        }
    }

    /** Keeps programmes loaded for the rows and times around what's on screen. */
    private fun ensureLoaded() {
        val s = _state.value
        if (s.channels.isEmpty()) return
        val f = s.focus
        val needRows = (s.firstRow - ROWS / 2).coerceAtLeast(0) to (s.firstRow + ROWS + ROWS / 2).coerceAtMost(s.channels.size)
        val needFrom = f.viewStartMs - NAV_MARGIN_MS
        val needTo = f.viewStartMs + visibleMs + NAV_MARGIN_MS
        val l = loaded
        if (l != null && l.rowFrom <= needRows.first && l.rowTo >= needRows.second && l.fromMs <= needFrom && l.toMs >= needTo) return
        val rowFrom = (s.firstRow - ROWS).coerceAtLeast(0)
        val rowTo = (s.firstRow + 2 * ROWS).coerceAtMost(s.channels.size)
        val from = f.viewStartMs - LOAD_MARGIN_MS
        val to = f.viewStartMs + visibleMs + LOAD_MARGIN_MS
        val ids = s.channels.subList(rowFrom, rowTo).mapNotNullTo(HashSet()) { it.epgId }
        val target = Loaded(rowFrom, rowTo, from, to, ids)
        loaded = target
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val found = runCatching { live.programmes(ids, from, to) }.getOrDefault(emptyMap())
            if (loaded == target) _state.update { it.copy(programmes = found) }
        }
    }

    companion object {
        /** Rows on screen (design: 8 rows of 78 px). */
        const val ROWS = 8
        const val CATCHUP_DAYS = 7
        const val GUIDE_DAYS = 7
        private const val NAV_MARGIN_MS = 4 * 3_600_000L
        private const val LOAD_MARGIN_MS = 8 * 3_600_000L
    }
}
