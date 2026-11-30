package app.shasha.tv.ui.screens.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveGroupInfo
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.LiveSort
import app.shasha.tv.data.OnNow
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ProgrammeEntity
import app.shasha.tv.data.db.StartScreen
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.NetworkMonitor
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

data class LiveUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val groups: List<LiveGroupInfo> = emptyList(),
    val group: LiveGroup? = null,
    val channels: List<LiveChannel> = emptyList(),
    val sort: LiveSort = LiveSort.NUMBER,
    val sourceCount: Int = 0,
    /** Bumped when the list is replaced, so the screen moves focus to [focusKey]. */
    val listVersion: Int = 0,
    val focusKey: String? = null,
)

sealed interface LiveEvent {
    data class OpenPlayer(val key: String) : LiveEvent
}

/** 04-01 Live TV. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LiveViewModel @Inject constructor(
    private val live: LiveRepository,
    private val liveSession: LiveSession,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
    val player: PlayerController,
    settings: SettingsRepo,
    network: NetworkMonitor,
) : ViewModel() {
    private val _state = MutableStateFlow(LiveUiState())
    val state: StateFlow<LiveUiState> = _state.asStateFlow()

    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val favourites: StateFlow<Set<String>> = profile
        .flatMapLatest { live.favouriteKeys(it?.id) }
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val clock: StateFlow<ClockFormat> = settings.settings.map { it.clock }.stateIn(viewModelScope, SharingStarted.Eagerly, ClockFormat.AUTO)
    val online: StateFlow<Boolean> = network.online.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _onNow = MutableStateFlow<Map<String, OnNow>>(emptyMap())
    val onNow: StateFlow<Map<String, OnNow>> = _onNow.asStateFlow()

    private val _focused = MutableStateFlow<LiveChannel?>(null)
    val focused: StateFlow<LiveChannel?> = _focused.asStateFlow()

    private val _upcoming = MutableStateFlow<List<ProgrammeEntity>>(emptyList())
    val upcoming: StateFlow<List<ProgrammeEntity>> = _upcoming.asStateFlow()

    private val _now = MutableStateFlow(System.currentTimeMillis())
    /** Updated every 30 s for progress bars. */
    val now: StateFlow<Long> = _now.asStateFlow()

    val playback = player.state

    private val _events = Channel<LiveEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val zap = ZapEntry(viewModelScope, live, { profile.value }) { open(it) }

    private var groupJob: Job? = null
    private var previewJob: Job? = null

    init {
        viewModelScope.launch {
            // Wait for the active profile (Kids limits, favourites, start group) before the first load.
            profileSession.activeId.first()?.let { id -> profile.first { it?.id == id } }
            load(firstTime = true)
        }
        // A sync or a removed source changed the list.
        viewModelScope.launch { live.indexer.version.drop(1).collect { load(firstTime = false) } }
        viewModelScope.launch { settings.settings.map { it.cleanup }.drop(1).collect { load(firstTime = false) } }
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                _now.value = System.currentTimeMillis()
                refreshOnNow()
            }
        }
    }

    fun retry() = viewModelScope.launch { load(firstTime = false) }

    private suspend fun load(firstTime: Boolean) {
        runCatching {
            val p = profile.value
            val groups = live.groups(p)
            val sources = live.sourceCount()
            val wanted = _state.value.group
                ?: liveSession.group(p?.id)
                ?: p?.takeIf { it.start == StartScreen.CHANNEL_GROUP }?.channelGroup?.let { LiveGroup.Named(it) }
            val available = groups.filter { it.count > 0 }.map { it.group }
            val group = wanted?.takeIf { w -> groups.any { it.group == w } && (w == LiveGroup.Favourites || w in available) }
                ?: available.firstOrNull { it != LiveGroup.Favourites }
                ?: available.firstOrNull()
                ?: LiveGroup.Favourites
            _state.update { it.copy(loading = false, error = false, groups = groups, sourceCount = sources) }
            showGroup(group, focusKey = if (firstTime) liveSession.focusKey else _focused.value?.key)
        }.onFailure {
            _state.update { it.copy(loading = false, error = true) }
        }
    }

    /** Shows a group's channels (focus on a group row, debounced by the screen, or OK). */
    fun selectGroup(group: LiveGroup) {
        if (group == _state.value.group) return
        groupJob?.cancel()
        groupJob = viewModelScope.launch { showGroup(group, focusKey = null) }
    }

    private suspend fun showGroup(group: LiveGroup, focusKey: String?) {
        val p = profile.value
        liveSession.setGroup(p?.id, group)
        val channels = live.channels(group, p, _state.value.sort)
        val focus = channels.firstOrNull { it.key == focusKey } ?: channels.firstOrNull()
        _state.update { it.copy(group = group, channels = channels, focusKey = focus?.key, listVersion = it.listVersion + 1) }
        refreshOnNow()
    }

    fun setSort(sort: LiveSort) {
        if (sort == _state.value.sort) return
        _state.update { it.copy(sort = sort) }
        val g = _state.value.group ?: return
        viewModelScope.launch { showGroup(g, _focused.value?.key) }
    }

    /** A channel got focus: details now, muted preview after it settles (600 ms). */
    fun focus(channel: LiveChannel) {
        if (_focused.value?.key == channel.key) return
        _focused.value = channel
        liveSession.focusKey = channel.key
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _upcoming.value = emptyList()
            delay(ShashaMotion.PreviewDebounceMs.toLong())
            player.play(channel, PlayMode.PREVIEW)
            _upcoming.value = live.upcoming(channel, System.currentTimeMillis())
        }
    }

    /** Screen came back (from the player or the background): resume the preview of the focused channel. */
    fun resume() {
        val key = liveSession.focusKey
        if (key != null && key != _focused.value?.key) {
            // The player zapped to another channel: follow it here.
            viewModelScope.launch {
                val c = _state.value.channels.firstOrNull { it.key == key } ?: live.channel(key) ?: return@launch
                _focused.value = c
                _state.update { it.copy(focusKey = key, listVersion = it.listVersion + 1) }
                player.play(c, PlayMode.PREVIEW)
                _upcoming.value = live.upcoming(c, System.currentTimeMillis())
            }
            return
        }
        val c = _focused.value ?: return
        player.play(c, PlayMode.PREVIEW)
    }

    fun open(channel: LiveChannel) {
        liveSession.list = _state.value.channels.takeIf { list -> list.any { it.key == channel.key } } ?: listOf(channel)
        liveSession.listGroup = _state.value.group
        liveSession.focusKey = channel.key
        _focused.value = channel
        player.play(channel, PlayMode.FULL)
        _events.trySend(LiveEvent.OpenPlayer(channel.key))
    }

    fun toggleFavourite(channel: LiveChannel) {
        val p = profile.value ?: return
        val on = channel.key !in favourites.value
        viewModelScope.launch {
            live.setFavourite(p.id, channel.key, on)
            _state.update { s ->
                s.copy(groups = s.groups.map { if (it.group == LiveGroup.Favourites) it.copy(count = it.count + if (on) 1 else -1) else it })
            }
            if (_state.value.group == LiveGroup.Favourites) showGroup(LiveGroup.Favourites, channel.key)
        }
    }

    private suspend fun refreshOnNow() {
        val list = _state.value.channels
        _onNow.value = runCatching { live.onNow(list, System.currentTimeMillis()) }.getOrDefault(emptyMap())
    }
}
