package app.shasha.tv.ui.screens.sports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.sports.FieldEvent
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.FollowMode
import app.shasha.core.sports.Follows
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.LeagueGroup
import app.shasha.core.sports.SportKind
import app.shasha.core.sports.SportsBoard
import app.shasha.core.sports.SportsFeed
import app.shasha.core.sports.SportsTab
import app.shasha.core.sports.Team
import app.shasha.core.sports.TeamDirectory
import app.shasha.core.sports.asTeam
import app.shasha.core.sports.dayBounds
import app.shasha.tv.data.ChannelIndexer
import app.shasha.tv.data.GameChannels
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.FollowedCompetitionEntity
import app.shasha.tv.data.db.FollowedTeamEntity
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.playback.GameWatch
import app.shasha.tv.ui.screens.vod.GameChannel
import app.shasha.tv.ui.screens.vod.GameItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** One league on the day list with its games' channels. */
data class GroupUi(val group: LeagueGroup, val games: List<GameItem>)

/** A followed team's tile under Yours: its live, next or last game, when one is known (today or tomorrow). */
/** [photo]: a followed fighter's, player's, driver's or golfer's photo, once known. */
data class TeamTile(val team: Team, val game: GameItem?, val photo: String? = null)

/** What the Sports screen (6.1) shows. [day] is days from today, -1 to 3. */
data class SportsUiState(
    val loading: Boolean = true,
    val kids: Boolean = false,
    val tabs: List<SportsTab> = listOf(SportsTab.ForYou),
    val tab: SportsTab = SportsTab.ForYou,
    val day: Int = 0,
    val dayLoading: Boolean = false,
    val live: List<GameItem> = emptyList(),
    val groups: List<GroupUi> = emptyList(),
    /** F1 sessions and golf tournaments on the picked day, as leaderboards. */
    val fields: List<FieldEvent> = emptyList(),
    val teams: List<TeamTile> = emptyList(),
    val follows: Follows = Follows(),
    val today: LocalDate = LocalDate.now(),
    val nowMs: Long = System.currentTimeMillis(),
)

/**
 * The Sports screen (6.1): tabs (For you, then sports), a day picker (yesterday to three days ahead), live
 * cards for the tab, the picked day's games by league and the followed teams. Today comes from the list Home
 * already keeps; another day is asked for only when picked. Channels come from [GameChannels], as on Home.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SportsViewModel @Inject constructor(
    private val feed: SportsFeed,
    private val db: ShashaDatabase,
    private val gameChannels: GameChannels,
    private val liveSession: LiveSession,
    private val gameWatch: GameWatch,
    indexer: ChannelIndexer,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
    settingsRepo: SettingsRepo,
) : ViewModel() {
    private val photos = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val photosAsked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow(SportsUiState())
    val state: StateFlow<SportsUiState> = _state.asStateFlow()

    private data class Inputs(val p: ProfileEntity?, val teams: List<FollowedTeamEntity>, val follows: Follows, val version: Int)
    private var inputs: Inputs? = null
    private var loadJob: Job? = null

    /** Today's and the picked day's games with their channels, so a tab change needs no request. */
    private var todayItems: List<GameItem> = emptyList()
    private var dayItems: List<GameItem> = emptyList()
    private var tomorrowGames: List<Game> = emptyList()
    private var todayFields: List<FieldEvent> = emptyList()
    private var dayFields: List<FieldEvent> = emptyList()

    init {
        viewModelScope.launch {
            profile.flatMapLatest { p ->
                val teams = p?.let { db.teams().observe(it.id) } ?: flowOf(emptyList())
                val comps = p?.let { db.teams().observeCompetitions(it.id) } ?: flowOf(emptyList())
                combine(teams, comps, indexer.version) { t, c, v -> Inputs(p, t, followsOf(t, c), v) }
            }.distinctUntilChanged().collect { i ->
                inputs = i
                reload(full = true)
            }
        }
        // Scores and clocks move on: refresh every minute while the screen is shown.
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                if (_state.subscriptionCount.value == 0 || loadJob?.isActive == true) continue
                reload(full = false)
            }
        }
    }

    fun selectTab(tab: SportsTab) {
        if (tab == _state.value.tab) return
        _state.update { it.copy(tab = tab, dayLoading = it.day != 0) }
        // Another day holds only the sports asked for; a new tab may need its sport.
        if (_state.value.day != 0) reload(full = false) else publish()
    }

    fun selectDay(day: Int) {
        if (day == _state.value.day || day !in DAYS) return
        _state.update { it.copy(day = day, dayLoading = day != 0) }
        // Back to today reloads too (the feed keeps the day): the tabs follow the picked day.
        if (day == 0) { dayItems = todayItems; dayFields = todayFields; publish() }
        reload(full = false)
    }

    private fun reload(full: Boolean) {
        val i = inputs ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch(Dispatchers.Default) { runCatching { load(i, full) } }
    }

    private suspend fun load(i: Inputs, full: Boolean) {
        val p = i.p
        if (p?.kids == true) {
            _state.update { it.copy(loading = false, kids = true, live = emptyList(), groups = emptyList(), fields = emptyList(), teams = emptyList()) }
            return
        }
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val (start, end) = dayBounds(today, zone)
        // Today: what kicks off today, and a game still live from last night.
        val todayGames = feed.games(start, end).filter { it.kickoffMs >= start || it.status == GameStatus.LIVE }
        todayItems = gameChannels.items(p, i.follows, todayGames)
        todayFields = runCatching { feed.fields(start, end) }.getOrDefault(emptyList())
        val followedSports = followedSports(i.follows)
        if (full) {
            val teamSports = i.teams.mapNotNullTo(HashSet()) { FollowCatalog.sportOfId(it.teamId) }
            tomorrowGames = if (teamSports.isEmpty()) emptyList() else runCatching { feed.day(today.plusDays(1), zone, teamSports) }.getOrDefault(emptyList())
        }
        val s = _state.value
        // A tour or a Grand Prix on the picked day brings its tab, even when nothing of it is on today.
        dayFields = if (s.day == 0) todayFields else {
            val (from, to) = dayBounds(today.plusDays(s.day.toLong()), zone)
            runCatching { feed.fields(from, to) }.getOrDefault(emptyList())
        }
        val tabs = SportsBoard.tabs(followedSports, todayGames, todayFields + dayFields)
        val tab = s.tab.takeIf { it in tabs } ?: SportsTab.ForYou
        dayItems = if (s.day == 0) todayItems else {
            val kinds = when (tab) {
                is SportsTab.Of -> setOf(tab.sport)
                SportsTab.ForYou -> followedSports.toSet().ifEmpty { SportKind.entries.toSet() }
            }
            val other = runCatching { feed.day(today.plusDays(s.day.toLong()), zone, kinds) }.getOrDefault(emptyList())
            gameChannels.items(p, i.follows, other)
        }
        // Each team's game today, else tomorrow's (matched to channels too, so its panel can play it).
        val picks = i.teams.sortedByDescending { it.pinned }.map { t ->
            t to (SportsBoard.gameFor(t.teamId, todayGames, now) ?: SportsBoard.gameFor(t.teamId, tomorrowGames, now))
        }
        val later = gameChannels.items(p, i.follows, picks.mapNotNull { it.second }.filter { g -> todayItems.none { it.game.id == g.id } }.distinctBy { it.id })
        val tiles = picks.map { (t, g) ->
            val item = g?.let { x -> todayItems.firstOrNull { it.game.id == x.id } ?: later.firstOrNull { it.game.id == x.id } }
            val team = g?.let { if (it.home.id == t.teamId) it.home else it.away } ?: TeamDirectory.saved(t.teamId, t.name, t.competition).asTeam()
            TeamTile(team, item, photos[t.teamId])
        }
        _state.update { it.copy(loading = false, kids = false, tabs = tabs, tab = tab, teams = tiles, follows = i.follows, today = today, nowMs = now, dayLoading = false) }
        publish()
        // People's photos, asked once each (the feed keeps profiles a day).
        tiles.map { it.team.id }.filter { FollowCatalog.isPerson(it) && photosAsked.add(it) }.forEach { id ->
            viewModelScope.launch {
                val url = runCatching { feed.athlete(id)?.photoUrl }.getOrNull() ?: return@launch
                photos[id] = url
                _state.update { s -> s.copy(teams = s.teams.map { if (it.team.id == id) it.copy(photo = url) else it }) }
            }
        }
    }

    /** Live cards and the day list for the chosen tab, from the games already loaded. */
    private fun publish() {
        val s = _state.value
        val f = s.follows
        val byId = (todayItems + dayItems).associateBy { it.game.id }
        val live = SportsBoard.live(todayItems.map { it.game }, s.tab, f, s.nowMs).mapNotNull { byId[it.id] }
        val except = if (s.day == 0) live.mapTo(HashSet()) { it.game.id } else emptySet()
        val groups = SportsBoard.groups(dayItems.map { it.game }, s.tab, f, except).map { g -> GroupUi(g, g.games.mapNotNull { byId[it.id] }) }
        _state.update { it.copy(live = live, groups = groups, fields = SportsBoard.fields(dayFields, s.tab, f)) }
    }

    private fun followedSports(f: Follows): List<SportKind> =
        FollowCatalog.sports(f.teams.mapNotNull(FollowCatalog::sportOfId), f.competitions.keys)

    private fun followsOf(teams: List<FollowedTeamEntity>, comps: List<FollowedCompetitionEntity>) = Follows(
        teams = teams.mapTo(HashSet()) { it.teamId },
        competitions = comps.associate { it.competitionId to (runCatching { FollowMode.valueOf(it.mode) }.getOrNull() ?: FollowMode.ALL) },
        pinnedTeam = teams.firstOrNull { it.pinned }?.teamId,
    )

    /** Play [channel] for [item]; ▲▼ and CH± in the player switch between the game's channels. */
    fun watchGame(item: GameItem, channel: GameChannel) {
        liveSession.list = item.channels.map { it.channel }
        liveSession.listGroup = LiveGroup.Named(item.game.home.name + " – " + item.game.away.name)
        liveSession.focusKey = channel.channel.key
        gameWatch.follow(item.game)
    }

    private val _gameDetail = MutableStateFlow<Map<String, Game>>(emptyMap())
    /** Games with their events, stats and line-ups, fetched when their panel opens. */
    val gameDetail: StateFlow<Map<String, Game>> = _gameDetail.asStateFlow()

    fun loadGame(id: String) {
        viewModelScope.launch { runCatching { feed.game(id) }.getOrNull()?.let { g -> _gameDetail.update { it + (id to g) } } }
    }

    /** Sports whose requests for the day are used up, and when their scores update again. */
    fun pausedUntil(kind: SportKind): Long? = feed.resumeAtFor(kind)

    /** A game shown anywhere on the screen, by id. */
    fun item(id: String): GameItem? = (todayItems + dayItems).firstOrNull { it.game.id == id }
        ?: _state.value.teams.firstNotNullOfOrNull { t -> t.game?.takeIf { it.game.id == id } }

    companion object {
        val DAYS = -1..3
    }
}
