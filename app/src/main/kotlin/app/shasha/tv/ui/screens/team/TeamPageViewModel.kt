package app.shasha.tv.ui.screens.team

import app.shasha.core.sports.AlertLevel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.FollowMode
import app.shasha.core.sports.Follows
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.LeagueAnswer
import app.shasha.core.sports.LeagueFeed
import app.shasha.core.sports.Scorer
import app.shasha.core.sports.Seasons
import app.shasha.core.sports.SportKind
import app.shasha.core.sports.SportsFeed
import app.shasha.core.sports.TableRow
import app.shasha.core.sports.Team
import app.shasha.core.sports.TeamSeason
import app.shasha.core.sports.TeamSummary
import app.shasha.tv.data.GameChannels
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.ProgrammeKey
import app.shasha.tv.data.ReplayRepository
import app.shasha.tv.data.db.FollowedTeamEntity
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ReminderEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.playback.GameWatch
import app.shasha.tv.ui.navigation.TeamPageRoute
import app.shasha.tv.ui.screens.sportsweek.WeekMessage
import app.shasha.tv.ui.screens.vod.GameChannel
import app.shasha.tv.ui.screens.vod.GameItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class TeamUiState(
    val team: Team,
    val sport: SportKind? = null,
    val kids: Boolean = false,
    val loading: Boolean = true,
    /** The profile's follow of this team; null when it doesn't follow it. */
    val follow: FollowedTeamEntity? = null,
    val leagueId: String? = null,
    val leagueName: String? = null,
    val season: Int? = null,
    val row: TableRow? = null,
    /** The team's best scorer among the league's top scorers; [scorersKnown] says whether the list came. */
    val topScorer: Scorer? = null,
    val scorersKnown: Boolean = false,
    val summary: TeamSummary? = null,
    val items: Map<String, GameItem> = emptyMap(),
    /** The plan doesn't have this season: only yesterday to tomorrow is known. */
    val notInPlan: LeagueAnswer.NotInPlan? = null,
    /** The season's games couldn't be asked (yet): only yesterday to tomorrow is known. */
    val partial: Boolean = false,
    val watched: Int = 0,
    /** A fighter's, player's, driver's or golfer's profile, with their photo. */
    val athlete: app.shasha.core.sports.Athlete? = null,
    /** A fighter, player, driver or golfer: no table, scorers or goals. */
    val person: Boolean = false,
) {
    val alertLevel: AlertLevel? get() = follow?.let { f -> runCatching { AlertLevel.valueOf(f.alertLevel) }.getOrNull() ?: if (f.alerts) AlertLevel.GOALS else AlertLevel.OFF }
}

/**
 * Team page: the team's next game, what comes after, recent results and a few numbers, from its season's games
 * ([LeagueFeed.teamGames], football) or, when the plan doesn't have the season, the day lists from yesterday to
 * tomorrow. Its league table gives the position and points, the league's scorers its top scorer.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TeamPageViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val feed: SportsFeed,
    private val league: LeagueFeed,
    private val db: ShashaDatabase,
    private val gameChannels: GameChannels,
    private val liveSession: LiveSession,
    private val gameWatch: GameWatch,
    replays: ReplayRepository,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
    settingsRepo: SettingsRepo,
) : ViewModel() {
    private val route = handle.toRoute<TeamPageRoute>()
    private val teamId = route.teamId
    private val zone = ZoneId.systemDefault()
    private val sport = FollowCatalog.sportOfId(teamId)

    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val reminders: StateFlow<Set<ProgrammeKey>> = profileSession.activeId.flatMapLatest { replays.reminders(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _state = MutableStateFlow(TeamUiState(Team(teamId, route.name, route.short, route.color, route.crest), sport, person = FollowCatalog.isPerson(teamId)))
    val state: StateFlow<TeamUiState> = _state.asStateFlow()

    private val _message = MutableStateFlow<Pair<WeekMessage, Long>?>(null)
    val message: StateFlow<Pair<WeekMessage, Long>?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    private var follows = Follows()

    init {
        viewModelScope.launch {
            profile.flatMapLatest { p ->
                val teams = p?.let { db.teams().observe(it.id) } ?: flowOf(emptyList())
                val comps = p?.let { db.teams().observeCompetitions(it.id) } ?: flowOf(emptyList())
                combine(teams, comps) { t, c -> Triple(p, t, c) }
            }.collect { (p, t, c) ->
                follows = Follows(
                    teams = t.mapTo(HashSet()) { it.teamId },
                    competitions = c.associate { it.competitionId to (runCatching { FollowMode.valueOf(it.mode) }.getOrNull() ?: FollowMode.ALL) },
                    pinnedTeam = t.firstOrNull { it.pinned }?.teamId,
                )
                _state.update { it.copy(kids = p?.kids == true, follow = t.firstOrNull { f -> f.teamId == teamId }) }
            }
        }
        // "You watched": this team's games the profile played this season.
        viewModelScope.launch {
            combine(profile.filterNotNull(), _state.map { it.season to it.leagueId }.distinctUntilChanged()) { p, s -> p to s }
                .flatMapLatest { (p, s) ->
                    val (season, leagueId) = s
                    if (season == null) flowOf(0) else db.teams().observeWatchedCount(p.id, teamId, seasonStart(leagueId, season))
                }.collect { n -> _state.update { it.copy(watched = n) } }
        }
        viewModelScope.launch(Dispatchers.Default) { runCatching { load() } }
        // Live or about to start: ask again every so often (the feeds keep game-day answers a couple of minutes).
        viewModelScope.launch(Dispatchers.Default) {
            while (true) {
                delay(REFRESH_MS)
                val next = _state.value.summary?.next ?: continue
                if (next.status == GameStatus.LIVE || kotlin.math.abs(next.kickoffMs - System.currentTimeMillis()) < 30 * 60_000L) runCatching { refresh() }
            }
        }
    }

    private fun seasonStart(leagueId: String?, season: Int): Long {
        val calendar = Seasons.label(leagueId ?: "", season).length == 4
        return (if (calendar) LocalDate.of(season, 1, 1) else LocalDate.of(season, 7, 1)).atStartOfDay(zone).toInstant().toEpochMilli()
    }

    private var recent: List<Game> = emptyList()
    private var seasonGames: List<Game> = emptyList()

    private suspend fun load() {
        // A person's page: their profile and photo, asked alongside the games.
        viewModelScope.launch { feed.athlete(teamId)?.let { a -> _state.update { it.copy(athlete = a) } } }
        val today = LocalDate.now(zone)
        recent = recentGames(today)
        // The team's name, short name and crest as the provider has them (the opener may have known less).
        (recent.firstOrNull { it.home.id == teamId }?.home ?: recent.firstOrNull { it.away.id == teamId }?.away)?.let { t ->
            _state.update { s -> s.copy(team = s.team.copy(name = s.team.name.ifEmpty { t.name }, crestUrl = s.team.crestUrl ?: t.crestUrl)) }
        }
        val leagueGuess = recent.firstNotNullOfOrNull { g -> g.competitionId?.takeIf { g.round?.startsWith("Regular Season", true) == true } }
            ?: recent.firstNotNullOfOrNull { it.competitionId }
        val season = Seasons.current(leagueGuess ?: "", today, recent.firstNotNullOfOrNull { it.season })
        _state.update { it.copy(season = season) }
        publish(partial = true)
        if (FollowCatalog.isOldId(teamId) || FollowCatalog.isPerson(teamId)) {
            publish(partial = false)
            return
        }
        // One question at a time (a few a minute on the free plan), again a minute later when it couldn't be asked.
        for (attempt in 0 until RETRIES) {
            if (attempt > 0) delay(60_000)
            when (val a = league.teamGames(teamId, season)) {
                is LeagueAnswer.Ok -> { seasonGames = a.value; publish(partial = false) }
                is LeagueAnswer.NotInPlan -> {
                    // The rest (table, scorers) would be refused the same way.
                    _state.update { it.copy(notInPlan = a) }
                    publish(partial = true)
                    return
                }
                LeagueAnswer.Unavailable -> {}
            }
            val lg = _state.value.summary?.mainLeague ?: leagueGuess
            if (lg != null && _state.value.row == null) {
                league.table(lg, season).let { t -> (t as? LeagueAnswer.Ok)?.value?.firstOrNull { it.team.id == teamId } }?.let { r -> _state.update { it.copy(row = r) } }
            }
            if (lg != null && !_state.value.scorersKnown) {
                (league.scorers(lg, season) as? LeagueAnswer.Ok)?.value?.let { list ->
                    _state.update { it.copy(topScorer = list.filter { s -> s.team.id == teamId }.maxByOrNull { s -> s.goals }, scorersKnown = true) }
                }
            }
            val s = _state.value
            if (seasonGames.isNotEmpty() && (lg == null || (s.row != null && s.scorersKnown))) return
        }
    }

    private suspend fun refresh() {
        recent = recentGames(LocalDate.now(zone))
        if (seasonGames.isNotEmpty()) _state.value.season?.let { season -> (league.teamGames(teamId, season) as? LeagueAnswer.Ok)?.value?.let { seasonGames = it } }
        publish(partial = _state.value.partial)
    }

    /** The team's games yesterday, today and tomorrow from the day lists (live-updated and cached by the feed). */
    private suspend fun recentGames(today: LocalDate): List<Game> {
        val kinds = setOf(sport ?: SportKind.FOOTBALL)
        return (-1L..1L).flatMap { d ->
            val date = today.plusDays(d)
            if (!feed.covers(date)) emptyList() else runCatching { feed.day(date, zone, kinds) }.getOrDefault(emptyList())
        }.filter { it.home.id == teamId || it.away.id == teamId }
    }

    private suspend fun publish(partial: Boolean) {
        // The day lists are fresher for today's games; the season fills the rest.
        val byId = LinkedHashMap<String, Game>()
        seasonGames.forEach { byId[it.id] = it }
        recent.forEach { byId[it.id] = it }
        val summary = TeamSeason.summarize(teamId, byId.values.toList(), System.currentTimeMillis())
        val shown = listOfNotNull(summary.next) + summary.comingUp
        val items = gameChannels.items(profile.value, follows, shown).associateBy { it.game.id }
        val leagueId = summary.mainLeague
        val leagueName = leagueId?.let { id -> FollowCatalog.byId(id)?.name }
            ?: byId.values.firstOrNull { it.competitionId == leagueId }?.competition?.substringAfterLast(" · ")
        _state.update { it.copy(loading = false, summary = summary, items = items, partial = partial, leagueId = leagueId ?: it.leagueId, leagueName = leagueName ?: it.leagueName) }
    }

    fun item(gameId: String): GameItem? = _state.value.items[gameId]

    /** The pill: follow the team (goal alerts), then full time only, no alerts, and round again. */
    fun cycleAlerts() {
        val s = _state.value
        val next = when (s.alertLevel) {
            null -> { follow(); return }
            AlertLevel.GOALS -> AlertLevel.FULL_TIME
            AlertLevel.FULL_TIME -> AlertLevel.OFF
            AlertLevel.OFF -> AlertLevel.GOALS
        }
        setAlerts(next)
    }

    fun setAlerts(level: AlertLevel) {
        val pid = profile.value?.id ?: return
        viewModelScope.launch {
            if (_state.value.follow == null) follow(level) else db.teams().setAlertLevel(pid, teamId, level.name)
        }
    }

    private fun follow(level: AlertLevel = AlertLevel.GOALS) {
        val pid = profile.value?.id ?: return
        val s = _state.value
        viewModelScope.launch {
            db.teams().upsertAll(listOf(FollowedTeamEntity(pid, teamId, s.team.name, s.leagueName, alerts = level != AlertLevel.OFF, alertLevel = level.name)))
        }
    }

    fun unfollow() {
        val pid = profile.value?.id ?: return
        viewModelScope.launch { db.teams().removeTeam(pid, teamId) }
    }

    /** Pin: this team wins Home's hero (one pin per profile). */
    fun setPinned(on: Boolean) {
        val pid = profile.value?.id ?: return
        viewModelScope.launch { if (on) db.teams().pinOnly(pid, teamId) else db.teams().unpinAll(pid) }
    }

    fun reminderKey(item: GameItem): ProgrammeKey? = item.best?.let { ProgrammeKey(it.channel.key, item.game.kickoffMs) }

    /** Blue: a reminder on the game's best channel at kick-off, or off again (as This week). */
    fun toggleReminder(item: GameItem) {
        val pid = profile.value?.id ?: return
        val best = item.best
        if (best == null) { _message.value = WeekMessage.NO_CHANNEL to System.nanoTime(); return }
        val g = item.game
        viewModelScope.launch {
            val on = ProgrammeKey(best.channel.key, g.kickoffMs) !in reminders.value
            if (on) db.replay().putReminder(ReminderEntity(pid, best.channel.key, g.kickoffMs, g.kickoffMs + (g.lengthMin + 30) * 60_000L,
                "${g.home.name} – ${g.away.name}", best.channel.name))
            else db.replay().removeReminder(pid, best.channel.key, g.kickoffMs)
            _message.value = (if (on) WeekMessage.REMINDER_ON else WeekMessage.REMINDER_OFF) to System.nanoTime()
        }
    }

    fun watchGame(item: GameItem, channel: GameChannel) {
        liveSession.list = item.channels.map { it.channel }
        liveSession.listGroup = LiveGroup.Named(item.game.home.name + " – " + item.game.away.name)
        liveSession.focusKey = channel.channel.key
        gameWatch.follow(item.game)
    }

    private val _gameDetail = MutableStateFlow<Map<String, Game>>(emptyMap())
    val gameDetail: StateFlow<Map<String, Game>> = _gameDetail.asStateFlow()

    fun loadGame(gameId: String) {
        val g = item(gameId)?.game ?: return
        if (g.status == GameStatus.SCHEDULED) return
        viewModelScope.launch { runCatching { feed.game(gameId) }.getOrNull()?.let { d -> _gameDetail.update { it + (gameId to d) } } }
    }

    fun pausedUntil(gameId: String): Long? = item(gameId)?.game?.sport?.let(feed::resumeAtFor)

    private companion object {
        const val RETRIES = 4
        const val REFRESH_MS = 90_000L
    }
}
