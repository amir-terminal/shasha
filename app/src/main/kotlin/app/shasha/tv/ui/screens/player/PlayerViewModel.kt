package app.shasha.tv.ui.screens.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.LiveSort
import app.shasha.tv.data.OnNow
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ProgrammeEntity
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.data.ReplayRepository
import app.shasha.tv.playback.PlayMode
import app.shasha.tv.playback.Replay
import app.shasha.tv.playback.PlayerController
import app.shasha.tv.ui.navigation.PlayerRoute
import app.shasha.tv.ui.screens.live.ZapEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PlayerEvent {
    data class Message(val text: Int) : PlayerEvent
}

/** The quick-zap strip (05-04): which channel of the list is highlighted while browsing with ◀▶. */
data class StripState(val visible: Boolean = false, val index: Int = 0)

/** The GOAL takeover (10.6): [scorer] scored [alert] in [game]; [meanwhile] is another followed game on now. */
data class GoalTakeoverState(
    val id: Long,
    val game: app.shasha.core.sports.Game,
    val alert: app.shasha.core.sports.ScoreAlert,
    val scorer: app.shasha.core.sports.Team,
    val meanwhile: app.shasha.core.sports.Game?,
    val canReplay: Boolean,
)

/** Which in-player match view is open: none, the live match strip (10.7) or Match centre (05-05). */
enum class MatchView { NONE, STRIP, CENTRE }

/** The Table tab: rows around the two teams, or why there are none. */
sealed interface MatchTable {
    data object Loading : MatchTable
    data class Rows(val rows: List<app.shasha.core.sports.TableRow>) : MatchTable
    data class NotInPlan(val from: Int?, val to: Int?) : MatchTable
    data object Unavailable : MatchTable
    data object None : MatchTable
}

/** 05-01 Player, with 05-04 Quick zap and 06-03 Stream error on top. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val live: LiveRepository,
    private val liveSession: LiveSession,
    profiles: ProfileRepository,
    private val profileSession: ProfileSession,
    val player: PlayerController,
    private val settingsRepo: SettingsRepo,
    private val replays: ReplayRepository,
    private val gameWatch: app.shasha.tv.playback.GameWatch,
    private val matchDay: app.shasha.tv.playback.MatchDayEngine,
    private val db: app.shasha.tv.data.db.ShashaDatabase,
    private val leagueFeed: app.shasha.core.sports.LeagueFeed,
    private val gamePicks: app.shasha.tv.data.GamePicks,
) : ViewModel(), app.shasha.tv.ui.screens.vodplayer.TracksHost {
    /** Match day (6.14): switches and alerts while a channel plays full screen. */
    val matchDayBanner: StateFlow<app.shasha.tv.playback.MatchDayBanner?> = matchDay.banner.also { matchDay.start() }

    /** The game chosen on Home; its score stays on screen whatever channel plays. */
    val game: StateFlow<app.shasha.core.sports.Game?> = gameWatch.game

    fun hideScore() = gameWatch.stop()

    private val _takeover = MutableStateFlow<GoalTakeoverState?>(null)
    /** The GOAL takeover (10.6): a followed team scored in the game whose score is on screen. */
    val takeover: StateFlow<GoalTakeoverState?> = _takeover.asStateFlow()
    private var takeoverIds = 0L

    fun closeTakeover() { _takeover.value = null }

    // ---- In-player match views: the live match strip (10.7) and Match centre (05-05)

    private val _matchView = MutableStateFlow(MatchView.NONE)
    val matchView: StateFlow<MatchView> = _matchView.asStateFlow()
    fun showMatch(v: MatchView) { _matchView.value = if (gameWatch.game.value == null) MatchView.NONE else v }

    /** The profile's other followed games today (Match day's list), for "Your other games". */
    val otherGames: StateFlow<List<app.shasha.core.sports.Game>> = matchDay.games
        .map { list -> list.map { it.game } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _table = MutableStateFlow<MatchTable>(MatchTable.Loading)
    val table: StateFlow<MatchTable> = _table.asStateFlow()
    private var tableFor: String? = null

    /** The game's league table, asked once per game (the Table tab). */
    fun loadTable() {
        val g = gameWatch.game.value ?: return
        if (tableFor == g.id) return
        tableFor = g.id
        val id = g.competitionId
        if (id == null) { _table.value = MatchTable.None; return }
        _table.value = MatchTable.Loading
        viewModelScope.launch {
            val season = app.shasha.core.sports.Seasons.current(id, java.time.LocalDate.now(), g.season)
            _table.value = when (val a = runCatching { leagueFeed.table(id, season) }.getOrDefault(app.shasha.core.sports.LeagueAnswer.Unavailable)) {
                is app.shasha.core.sports.LeagueAnswer.Ok ->
                    if (a.value.isEmpty()) MatchTable.None
                    else MatchTable.Rows(app.shasha.core.sports.MatchSheet.tableAround(a.value, listOf(g.home.id, g.away.id)))
                is app.shasha.core.sports.LeagueAnswer.NotInPlan -> MatchTable.NotInPlan(a.fromSeason, a.toSeason)
                else -> { tableFor = null; MatchTable.Unavailable }
            }
        }
    }

    /** Key moments can be jumped to only on a channel with catch-up, live (not already in a replay). */
    val canJump: Boolean get() = player.state.value.let { (it.channel?.catchupDays ?: 0) > 0 && it.replay == null }

    /** Jump to it / Watch moment: the channel's catch-up from just before [e]. */
    fun jumpTo(e: app.shasha.core.sports.GameEvent) {
        val g = gameWatch.game.value ?: return
        val c = player.state.value.channel ?: return
        if (c.catchupDays <= 0) return
        val w = app.shasha.core.sports.ScoreAlerts.replayWindow(g, e.minute, System.currentTimeMillis())
        _matchView.value = MatchView.NONE
        player.playReplay(c, app.shasha.tv.playback.Replay(w.first, w.last, "${e.minute}′ ${e.player}".trim()))
    }

    /** Replay goal: the channel's catch-up from just before the goal (only offered when the channel has catch-up). */
    fun replayGoal(t: GoalTakeoverState) {
        _takeover.value = null
        val c = player.state.value.channel ?: return
        if (c.catchupDays <= 0) return
        val w = app.shasha.core.sports.ScoreAlerts.replayWindow(t.game, t.alert.minute ?: return, System.currentTimeMillis())
        player.playReplay(c, app.shasha.tv.playback.Replay(w.first, w.last, t.scorer.name))
    }

    /**
     * Staying [SETTLE_MS] on one of a game's channels (the list it was opened with) remembers that channel for the
     * game and its competition, so the next match puts it first (ported from Aurora TV).
     */
    private fun learnPicks() = viewModelScope.launch {
        kotlinx.coroutines.flow.combine(gameWatch.game, player.state) { g, s -> g?.let { it to s.channel?.key } }
            .distinctUntilChanged { a, b -> a?.first?.id == b?.first?.id && a?.second == b?.second }
            .collectLatest { pair ->
                val (g, key) = pair ?: return@collectLatest
                if (key == null || liveSession.list.none { it.key == key }) return@collectLatest
                kotlinx.coroutines.delay(SETTLE_MS)
                gamePicks.settle(profileSession.activeId.value, g, key)
            }
    }

    /** Watches the score bug's game: a goal by a followed team (alerts not off), while live on the Player page, takes over. */
    private fun watchGoals() = viewModelScope.launch {
        var previous: app.shasha.core.sports.Game? = null
        gameWatch.game.collect { g ->
            val before = previous?.takeIf { it.id == g?.id }
            previous = g
            if (g == null || before == null) return@collect
            val pid = profileSession.activeId.value ?: return@collect
            val teams = runCatching { db.teams().observe(pid).first() }.getOrDefault(emptyList())
                .filter { it.alertLevel != app.shasha.core.sports.AlertLevel.OFF.name }.mapTo(HashSet()) { it.teamId }
            val goal = app.shasha.core.sports.ScoreAlerts.teamGoals(before, g, teams).lastOrNull() ?: return@collect
            val s = player.state.value
            if (!player.pageShown || s.replay != null || s.channel == null) return@collect
            val scorer = if (goal.teamId == g.home.id) g.home else g.away
            val meanwhile = matchDay.games.value.map { it.game }
                .firstOrNull { it.id != g.id && it.status == app.shasha.core.sports.GameStatus.LIVE }
            _matchView.value = MatchView.NONE
            _takeover.value = GoalTakeoverState(++takeoverIds, g, goal, scorer, meanwhile, canReplay = s.channel.catchupDays > 0 && goal.minute != null)
        }
    }
    /** The Player page came in or left: Match day and score alerts treat the game as watched only while it shows. */
    fun pageShown(shown: Boolean) = if (shown) player.pageEntered() else player.pageLeft()

    private val route = handle.toRoute<PlayerRoute>()
    private val startKey = route.channelKey

    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val favourites: StateFlow<Set<String>> = profile
        .flatMapLatest { live.favouriteKeys(it?.id) }
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val clock: StateFlow<ClockFormat> = settingsRepo.settings.map { it.clock }.stateIn(viewModelScope, SharingStarted.Eagerly, ClockFormat.AUTO)

    val playback = player.state

    private val _list = MutableStateFlow(liveSession.list)
    /** The channels CH ± and the strip go through: the group the user came from. */
    val list: StateFlow<List<LiveChannel>> = _list.asStateFlow()
    val listGroup: LiveGroup? get() = liveSession.listGroup

    private val _onNow = MutableStateFlow<Map<String, OnNow>>(emptyMap())
    val onNow: StateFlow<Map<String, OnNow>> = _onNow.asStateFlow()

    private val _upcoming = MutableStateFlow<List<ProgrammeEntity>>(emptyList())
    val upcoming: StateFlow<List<ProgrammeEntity>> = _upcoming.asStateFlow()

    private val _strip = MutableStateFlow(StripState())
    val strip: StateFlow<StripState> = _strip.asStateFlow()

    private val _events = Channel<PlayerEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val zap = ZapEntry(viewModelScope, live, { profile.value }) { play(it) }

    private var stripJob: Job? = null

    init {
        watchGoals()
        learnPicks()
        viewModelScope.launch {
            val current = player.state.value.channel
            val channel = current?.takeIf { it.key == startKey } ?: live.channel(startKey)
            if (channel == null) return@launch
            if (route.replayStartMs > 0) {
                val p = live.programmeAt(channel, route.replayStartMs)
                if (p == null) {
                    _events.send(PlayerEvent.Message(app.shasha.tv.R.string.guide_no_replay))
                    return@launch
                }
                player.playReplay(channel, Replay(p.startMs, p.stopMs, p.title))
                return@launch
            }
            if (_list.value.none { it.key == channel.key }) {
                // Opened without Live TV (start screen "Last channel"): zap through the channel's group.
                val group = channel.group?.let { LiveGroup.Named(it) } ?: LiveGroup.Named("")
                liveSession.listGroup = group
                _list.value = live.channels(group, profile.value, LiveSort.NUMBER).ifEmpty { listOf(channel) }
                liveSession.list = _list.value
            }
            player.play(channel, PlayMode.FULL)
        }
        // Each channel watched full screen goes into the profile's history (last channel, Watch Next later).
        viewModelScope.launch {
            player.state.map { s -> s.channel?.key?.takeIf { s.replay == null } }.distinctUntilChanged().filterNotNull().collect { key ->
                liveSession.focusKey = key
                val p = profile.value ?: profile.filterNotNull().first()
                live.watched(p.id, key)
                refreshGuide()
                preload()
            }
        }
        // Most watched channels count real watching only: a minute is credited after each full minute of
        // play, and the day counts once the channel has played for two minutes in one go (zapping never does).
        viewModelScope.launch {
            player.state.map { s -> s.channel?.key?.takeIf { s.replay == null } }.distinctUntilChanged().collectLatest { key ->
                if (key == null) return@collectLatest
                var session = 0L
                while (true) {
                    delay(CREDIT_EVERY_MS)
                    val s = player.state.value
                    if (s.channel?.key != key || s.status != app.shasha.tv.playback.PlayStatus.PLAYING) continue
                    session += CREDIT_EVERY_MS
                    val p = profile.value ?: continue
                    runCatching { live.keptWatching(p.id, key, CREDIT_EVERY_MS, countDay = session >= app.shasha.core.service.ChannelHabits.COUNT_AFTER_MS) }
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                refreshGuide()
            }
        }
        // Replay progress for Catch-up's "Watched" / "n % watched".
        viewModelScope.launch {
            while (true) {
                delay(PROGRESS_EVERY_MS)
                saveReplayProgress()
            }
        }
    }

    /** Remembers how far the replay got (also called when leaving the player). */
    fun saveReplayProgress() {
        val s = player.state.value
        val r = s.replay ?: return
        val c = s.channel ?: return
        val exo = player.player.value ?: return
        val pid = profile.value?.id ?: return
        if (s.status != app.shasha.tv.playback.PlayStatus.PLAYING && !s.ended) return
        val duration = exo.duration.takeIf { it > 0 && it != androidx.media3.common.C.TIME_UNSET } ?: (r.stopMs - r.startMs)
        val position = if (s.ended) duration else exo.currentPosition
        lastReplayPositionMs = position
        viewModelScope.launch { replays.saveProgress(pid, c.key, r.startMs, position, duration) }
    }

    private var lastReplayPositionMs = 0L

    /** Replay → the channel live. */
    fun watchLive() {
        val c = player.state.value.channel ?: return
        if (_list.value.none { it.key == c.key }) _list.value = _list.value + c
        player.play(c, PlayMode.FULL)
    }

    /** Back from the background: the player was released in onStop, start the channel again. */
    fun resume() {
        val s = player.state.value
        val c = s.channel ?: return
        if (s.status == app.shasha.tv.playback.PlayStatus.IDLE || player.player.value == null) {
            val r = s.replay
            if (r != null) player.playReplay(c, r, lastReplayPositionMs) else player.play(c, PlayMode.FULL)
        }
    }

    private fun index(key: String?): Int = _list.value.indexOfFirst { it.key == key }

    /** ▲▼ / CH ±: the next or previous channel in the list (wraps around). */
    fun zapBy(delta: Int) {
        if (player.state.value.replay != null) return
        val list = _list.value
        if (list.isEmpty()) return
        val from = index(player.state.value.channel?.key).coerceAtLeast(0)
        val target = list[Math.floorMod(from + delta, list.size)]
        play(target)
        showStrip(Math.floorMod(from + delta, list.size))
    }

    fun play(channel: LiveChannel) {
        if (channel.key == player.state.value.channel?.key) return
        if (index(channel.key) < 0) _list.value = _list.value + channel
        player.play(channel, PlayMode.FULL)
    }

    /** Yellow: back to the channel watched before this one. */
    fun lastChannel() {
        val p = profile.value ?: return
        viewModelScope.launch {
            val current = player.state.value.channel?.key
            val previous = live.recent(p.id, 3).firstOrNull { it.key != current }
            if (previous == null) _events.send(PlayerEvent.Message(app.shasha.tv.R.string.player_no_previous)) else play(previous)
        }
    }

    fun toggleFavourite() {
        val p = profile.value ?: return
        val key = player.state.value.channel?.key ?: return
        viewModelScope.launch { live.setFavourite(p.id, key, key !in favourites.value) }
    }

    // ---- strip

    fun showStrip(index: Int = index(player.state.value.channel?.key).coerceAtLeast(0)) {
        _strip.value = StripState(true, index)
        armStrip()
    }

    fun browseStrip(delta: Int) {
        val size = _list.value.size
        if (size == 0) return
        _strip.value = StripState(true, Math.floorMod(_strip.value.index + delta, size))
        armStrip()
    }

    fun watchStrip() {
        _list.value.getOrNull(_strip.value.index)?.let(::play)
        hideStrip()
    }

    fun hideStrip() {
        stripJob?.cancel()
        _strip.value = StripState()
    }

    private fun armStrip() {
        stripJob?.cancel()
        stripJob = viewModelScope.launch {
            refreshOnNowAroundStrip()
            delay(STRIP_HIDE_MS)
            _strip.value = StripState()
        }
    }

    // ---- guide

    private suspend fun refreshGuide() {
        val c = player.state.value.channel ?: return
        _upcoming.value = runCatching { live.upcoming(c, System.currentTimeMillis()) }.getOrDefault(emptyList())
        refreshOnNowAroundStrip()
    }

    /** What's on for the channels the strip and the channel list can show (around the current one). */
    private suspend fun refreshOnNowAroundStrip() {
        val list = _list.value
        if (list.isEmpty()) return
        val center = if (_strip.value.visible) _strip.value.index else index(player.state.value.channel?.key).coerceAtLeast(0)
        val window = (-WINDOW..WINDOW).map { list[Math.floorMod(center + it, list.size)] }.distinct()
        val found = runCatching { live.onNow(window, System.currentTimeMillis()) }.getOrDefault(emptyMap())
        _onNow.value = _onNow.value + found
    }

    /** Loads what's on for the channel list panel as it scrolls. */
    fun loadOnNow(channels: List<LiveChannel>) {
        viewModelScope.launch { _onNow.value = _onNow.value + runCatching { live.onNow(channels, System.currentTimeMillis()) }.getOrDefault(emptyMap()) }
    }

    // ---- Playback options (05-03): audio, subtitles from the stream, quality

    val settings: StateFlow<app.shasha.tv.platform.AppSettings?> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _subs = MutableStateFlow(app.shasha.tv.ui.screens.vodplayer.SubState())
    /** The stream's own subtitles (live has no addon files); [SubState.selected] follows what the player shows. */
    val subs: StateFlow<app.shasha.tv.ui.screens.vodplayer.SubState> = _subs.asStateFlow()
    override val maxHeight: StateFlow<Int?> = player.maxHeight
    override val rememberNote get() = app.shasha.tv.R.string.player_remember_channel
    override val qualityNote get() = app.shasha.tv.R.string.player_quality_all
    private var prefs: app.shasha.tv.data.db.PlaybackPrefsEntity? = null
    private var prefsFor: String? = null
    private var appliedFor: String? = null

    init { watchTracks() }

    private fun prefsKey(channelKey: String) = "live:$channelKey"

    private fun watchTracks() {
        // A new channel: read its remembered choice.
        viewModelScope.launch {
            player.state.map { it.channel?.key }.distinctUntilChanged().collectLatest { key ->
                prefs = null; prefsFor = key; appliedFor = null
                val pid = profile.value?.id ?: profile.filterNotNull().first().id
                if (key != null) prefs = runCatching { db.watch().prefs(pid, prefsKey(key)) }.getOrNull()
                applyPrefs()
            }
        }
        viewModelScope.launch { player.tracks.collect { refreshSubs(); applyPrefs() } }
    }

    private fun refreshSubs() {
        val text = player.textTracks()
        val options = text.mapIndexed { i, t ->
            app.shasha.core.service.SubtitleOption(
                id = "e$i", language = t.language,
                label = t.format.label ?: languageName(t.language) ?: "#${i + 1}",
                origin = app.shasha.core.service.SubtitleOrigin.EMBEDDED,
            )
        }
        val selected = text.indexOfFirst { it.selected }.takeIf { it >= 0 }?.let { "e$it" }
        _subs.value = _subs.value.copy(options = options, selected = selected)
    }

    /** Puts back the channel's remembered audio and subtitle language once its tracks are known. */
    private fun applyPrefs() {
        val key = prefsFor ?: return
        if (appliedFor == key) return
        val audio = player.audioTracks()
        if (audio.isEmpty() && player.textTracks().isEmpty()) return
        appliedFor = key
        val p = prefs ?: return
        p.audioLang?.let { lang ->
            audio.firstOrNull { !it.selected && same(it.language, lang) }?.let { player.selectTrack(androidx.media3.common.C.TRACK_TYPE_AUDIO, it) }
        }
        when {
            p.subOff -> if (_subs.value.selected != null) player.disableText()
            p.subLang != null -> _subs.value.options.firstOrNull { same(it.language, p.subLang) }?.let { selectSubtitle(it.id, remember = false) }
        }
    }

    private fun same(a: String?, b: String?) =
        app.shasha.core.service.Languages.normalize(a)?.let { it == app.shasha.core.service.Languages.normalize(b) } == true

    override fun audioTracks() = player.audioTracks()
    override fun videoHeights(): List<Int> = player.videoTracks().mapNotNull { it.format.height.takeIf { h -> h > 0 } }.distinct().sortedDescending()

    override fun selectAudio(t: app.shasha.tv.playback.TrackChoice) {
        player.selectTrack(androidx.media3.common.C.TRACK_TYPE_AUDIO, t)
        savePrefs { it.copy(audioLang = t.language) }
    }

    override fun setQuality(height: Int?) = player.setMaxHeight(height)

    override fun selectSubtitle(id: String?, remember: Boolean) {
        val opt = _subs.value.options.firstOrNull { it.id == id }
        player.disableText()
        if (opt != null) player.textTracks().getOrNull(opt.id.drop(1).toInt())?.let { player.selectTrack(androidx.media3.common.C.TRACK_TYPE_TEXT, it) }
        _subs.value = _subs.value.copy(selected = opt?.id)
        if (remember) savePrefs { it.copy(subLang = opt?.language, subOff = opt == null) }
    }

    override fun setSubtitleSize(i: Int) { viewModelScope.launch { settingsRepo.update { it.copy(subtitleSize = i) } } }
    override fun setSubtitleStyle(i: Int) { viewModelScope.launch { settingsRepo.update { it.copy(subtitleStyle = i) } } }

    private fun savePrefs(change: (app.shasha.tv.data.db.PlaybackPrefsEntity) -> app.shasha.tv.data.db.PlaybackPrefsEntity) {
        val pid = profile.value?.id ?: return
        val key = prefsFor ?: return
        val next = change(prefs ?: app.shasha.tv.data.db.PlaybackPrefsEntity(pid, prefsKey(key), null, null, false, 0))
        prefs = next
        viewModelScope.launch { runCatching { db.watch().savePrefs(next) } }
    }

    private fun languageName(code: String?): String? {
        val c = app.shasha.core.service.Languages.normalize(code) ?: return null
        val l = java.util.Locale.forLanguageTag(c)
        return l.getDisplayLanguage(l).takeIf { it.isNotBlank() && it != c }?.replaceFirstChar { it.titlecase(l) }
    }

    private fun preload() {
        val list = _list.value
        val i = index(player.state.value.channel?.key)
        if (i < 0 || list.size < 2) return player.preloadAround(emptyList())
        player.preloadAround(listOf(list[Math.floorMod(i + 1, list.size)], list[Math.floorMod(i - 1, list.size)]).distinct())
    }

    private companion object {
        const val STRIP_HIDE_MS = 5_000L
        /** Time on a game's channel before it counts as the viewer's pick. */
        const val SETTLE_MS = 2 * 60_000L
        const val WINDOW = 8
        const val PROGRESS_EVERY_MS = 15_000L
        const val CREDIT_EVERY_MS = 60_000L
    }
}
