package app.shasha.tv.ui.screens.multiview

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.shasha.core.model.SourceKind
import app.shasha.core.multiview.Multiview
import app.shasha.core.multiview.MultiviewLayout
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.LiveSort
import app.shasha.tv.data.OnNow
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.playback.MatchDayEngine
import app.shasha.tv.playback.MultiviewController
import app.shasha.tv.ui.navigation.MultiviewRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** An Xtream account Multiview would take past its stream limit, asked before the tiles start. */
data class LimitWarning(val account: String, val allowed: Int, val used: Int, val keep: List<Int>)

sealed interface MvEvent {
    /** A tile was changed to a channel whose account is now over its limit. */
    data class OverLimit(val account: String, val allowed: Int) : MvEvent
}

/**
 * Multiview (05-06): picks the first channels (the one playing, live followed games, favourites), checks the
 * Xtream stream limits, and drives [MultiviewController]. Score chips come from Match day's games.
 */
@HiltViewModel
class MultiviewViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val live: LiveRepository,
    private val liveSession: LiveSession,
    private val profileSession: ProfileSession,
    private val db: ShashaDatabase,
    matchDay: MatchDayEngine,
    val controller: MultiviewController,
) : ViewModel() {
    private val route = handle.toRoute<MultiviewRoute>()

    val tiles = controller.tiles
    val players = controller.players

    private val _layout = MutableStateFlow(MultiviewLayout.GRID)
    val layout: StateFlow<MultiviewLayout> = _layout.asStateFlow()

    private val _selected = MutableStateFlow(0)
    val selected: StateFlow<Int> = _selected.asStateFlow()

    private val _warning = MutableStateFlow<LimitWarning?>(null)
    val warning: StateFlow<LimitWarning?> = _warning.asStateFlow()

    private val _ready = MutableStateFlow(false)
    /** The first channels are known (and the limits accepted): the tiles can show. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _events = Channel<MvEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** Live games by the channel showing them, for the tiles' score chips. */
    val games: StateFlow<Map<String, Game>> = matchDay.games.map { items ->
        val out = LinkedHashMap<String, Game>()
        items.filter { it.game.status == GameStatus.LIVE }.forEach { g -> g.channels.take(6).forEach { c -> out.putIfAbsent(c.channel.key, g.game) } }
        out
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _list = MutableStateFlow<List<LiveChannel>>(emptyList())
    /** Channels for Change channel: the group the viewer came from. */
    val list: StateFlow<List<LiveChannel>> = _list.asStateFlow()
    val listGroup: LiveGroup? get() = liveSession.listGroup

    private val _onNow = MutableStateFlow<Map<String, OnNow>>(emptyMap())
    val onNow: StateFlow<Map<String, OnNow>> = _onNow.asStateFlow()

    private var session: Int? = null
    private var pending: List<LiveChannel> = emptyList()
    private var limits: Map<String, Int> = emptyMap()
    private var names: Map<String, String> = emptyMap()

    init {
        viewModelScope.launch {
            val start = route.channelKey?.let { live.channel(it) }
            val pid = profileSession.activeId.value
            val gameKeys = matchDay.games.value.filter { it.followed && it.game.status == GameStatus.LIVE }.mapNotNull { it.best?.channel?.key }
            val favs = runCatching { live.favouriteKeys(pid).first() }.getOrDefault(emptyList())
            // A clash from Home: just its two games. Otherwise the one playing, live followed games, favourites.
            val channels = if (route.second != null) listOfNotNull(start, live.channel(route.second))
                else Multiview.fill(start?.key, gameKeys, favs).mapNotNull { live.channel(it) }
            val sources = db.sources().all()
            limits = sources.filter { it.kind == SourceKind.XTREAM.name }.mapNotNull { s -> s.maxConnections?.let { s.id to it } }.toMap()
            names = sources.associate { it.id to it.name }
            _layout.value = if (channels.size <= 2) MultiviewLayout.SIDE else MultiviewLayout.GRID
            val srcs = channels.map { sourceOf(it) }
            val over = Multiview.overLimit(srcs, limits).entries.firstOrNull()
            if (over != null) {
                pending = channels
                _warning.value = LimitWarning(names[over.key] ?: "", over.value.second, over.value.first, Multiview.withinLimits(srcs, limits))
            } else {
                begin(channels)
            }
            loadList(start)
        }
    }

    private suspend fun sourceOf(c: LiveChannel): String? =
        runCatching { live.attempts(c.key).firstOrNull()?.candidate?.sourceId }.getOrNull()

    private fun begin(channels: List<LiveChannel>) {
        if (channels.size <= 2 && _layout.value != MultiviewLayout.SIDE) _layout.value = MultiviewLayout.SIDE
        val audio = route.audio.coerceIn(0, (channels.size - 1).coerceAtLeast(0))
        session = controller.open(channels, _layout.value, audio = audio)
        _selected.value = audio
        _ready.value = true
    }

    /** "Continue" on the stream-limit question: start every tile anyway. */
    fun acceptLimit() { _warning.value = null; begin(pending) }

    /** "Use N tiles": only the tiles within each account's limit. */
    fun keepWithinLimit() {
        val w = _warning.value ?: return
        _warning.value = null
        begin(w.keep.mapNotNull { pending.getOrNull(it) })
    }

    fun select(i: Int) {
        if (i !in 0 until _layout.value.tiles) return
        _selected.value = i
        controller.setAudio(i)
    }

    fun setLayout(l: MultiviewLayout) {
        _layout.value = l
        controller.setLayout(l)
        if (_selected.value >= l.tiles) select(0) else controller.setAudio(_selected.value)
    }

    fun change(i: Int, c: LiveChannel) {
        controller.setChannel(i, c)
        viewModelScope.launch {
            val src = sourceOf(c) ?: return@launch
            val shown = tiles.value.take(_layout.value.tiles).mapIndexed { j, t -> if (j == i) src else t.channel?.let { sourceOf(it) } }
            Multiview.overLimit(shown, limits)[src]?.let { (_, allowed) -> _events.send(MvEvent.OverLimit(names[src] ?: "", allowed)) }
        }
    }

    fun remove(i: Int) = controller.clear(i)

    /** Full screen on tile [i]: Multiview stops first so the player gets a free decoder. The channel's key. */
    fun fullScreen(i: Int): String? {
        val key = tiles.value.getOrNull(i)?.channel?.key ?: tiles.value.firstOrNull { it.channel != null }?.channel?.key
        controller.close(session)
        return key
    }

    fun resume() { if (_ready.value) controller.resume() }
    fun pause() = controller.pause()

    fun loadOnNow(channels: List<LiveChannel>) {
        viewModelScope.launch { _onNow.value = _onNow.value + runCatching { live.onNow(channels, System.currentTimeMillis()) }.getOrDefault(emptyMap()) }
    }

    private suspend fun loadList(start: LiveChannel?) {
        val fromSession = liveSession.list
        // Opened from Home or Sports the player's list can be just that channel: use its group then.
        _list.value = fromSession.takeIf { it.size > 1 } ?: run {
            val p = profileSession.activeId.value?.let { db.profiles().get(it) }
            val group = start?.group?.let { LiveGroup.Named(it) } ?: return@run fromSession
            runCatching { live.channels(group, p, LiveSort.NUMBER) }.getOrDefault(emptyList())
        }
        loadOnNow(tiles.value.mapNotNull { it.channel })
    }

    override fun onCleared() {
        session?.let { controller.close(it) }
    }
}
