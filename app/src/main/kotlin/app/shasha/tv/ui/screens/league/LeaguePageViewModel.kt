package app.shasha.tv.ui.screens.league

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.shasha.core.sports.ApiFootballFeed
import app.shasha.core.sports.EventImportance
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
import app.shasha.tv.data.GameChannels
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.FollowedCompetitionEntity
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.playback.GameWatch
import app.shasha.tv.ui.navigation.LeaguePageRoute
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class LeagueUiState(
    val competitionId: String = "",
    val kids: Boolean = false,
    val name: String = "",
    /** Country or region ("Spain"), when the catalog knows the league. */
    val detail: String? = null,
    val short: String = "",
    val color: Long = 0xFF4CC2FF,
    val ink: Long = 0xFF05070A,
    val season: Int? = null,
    /** The profile's follow of this league, null when it doesn't follow it. */
    val follow: FollowMode? = null,
    val myTeams: Set<String> = emptySet(),
    /** null while asking. */
    val table: LeagueAnswer<List<TableRow>>? = null,
    val scorers: LeagueAnswer<List<Scorer>>? = null,
    val rounds: List<String> = emptyList(),
    val roundIndex: Int = -1,
    val currentRound: String? = null,
    val fixtures: List<GameItem> = emptyList(),
    val fixturesLoading: Boolean = true,
    /** Fixtures are yesterday to tomorrow from the day lists (the plan has no matchdays for this season). */
    val recent: Boolean = false,
) {
    val round: String? get() = rounds.getOrNull(roundIndex)
}

/**
 * League page: the table, a matchday's games with their channels, and top scorers, through [LeagueFeed]. When the
 * sports plan doesn't have the season (the free plan stops at 2024) the page says so and lists the league's games
 * from yesterday to tomorrow instead. The pill follows the league and cycles its mode; the fixtures follow it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LeaguePageViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val feed: SportsFeed,
    private val league: LeagueFeed,
    private val db: ShashaDatabase,
    private val gameChannels: GameChannels,
    private val liveSession: LiveSession,
    private val gameWatch: GameWatch,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
    settingsRepo: SettingsRepo,
) : ViewModel() {
    private val id = handle.toRoute<LeaguePageRoute>().competitionId
    private val zone = ZoneId.systemDefault()

    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { pid -> pid?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow(FollowCatalog.byId(id).let { c ->
        LeagueUiState(competitionId = id, name = c?.name ?: "", detail = c?.detail, short = c?.short ?: "", color = c?.color ?: 0xFF4CC2FF, ink = c?.ink ?: 0xFF05070A)
    })
    val state: StateFlow<LeagueUiState> = _state.asStateFlow()

    private val _message = MutableStateFlow<Pair<String, Long>?>(null)
    /** A team that has no game in the shown matchday (the row's OK), with when. */
    val noGameFor: StateFlow<Pair<String, Long>?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }
    fun noGame(team: String) { _message.value = team to System.nanoTime() }

    private var follows = Follows()
    private var roundJob: Job? = null

    init {
        viewModelScope.launch {
            profile.flatMapLatest { p ->
                val teams = p?.let { db.teams().observe(it.id) } ?: flowOf(emptyList())
                val comps = p?.let { db.teams().observeCompetitions(it.id) } ?: flowOf(emptyList())
                combine(teams, comps) { t, c -> p to Follows(
                    teams = t.mapTo(HashSet()) { it.teamId },
                    competitions = c.associate { it.competitionId to (runCatching { FollowMode.valueOf(it.mode) }.getOrNull() ?: FollowMode.ALL) },
                ) }
            }.collect { (p, f) ->
                follows = f
                _state.update { it.copy(kids = p?.kids == true, follow = f.competitions[id], myTeams = f.teams) }
            }
        }
        viewModelScope.launch(Dispatchers.Default) { runCatching { load() } }
        // Live games: ask again while one is playing (the league feed keeps a live round two minutes).
        viewModelScope.launch(Dispatchers.Default) {
            while (true) {
                delay(REFRESH_MS)
                val s = _state.value
                if (s.fixtures.none { it.game.status == GameStatus.LIVE }) continue
                runCatching { if (s.recent) loadRecent() else s.round?.let { loadRound(it) } }
            }
        }
    }

    private suspend fun load() {
        val today = LocalDate.now(zone)
        val recent = recentGames(today)
        val season = Seasons.current(id, today, recent.firstNotNullOfOrNull { it.season })
        _state.update { s ->
            s.copy(season = season, name = s.name.ifEmpty { recent.firstOrNull()?.competition?.substringAfterLast(" · ") ?: id })
        }
        if (!id.startsWith(ApiFootballFeed.ID_PREFIX)) {
            // Only football leagues have tables here; other sports show their recent games.
            _state.update { it.copy(table = LeagueAnswer.Unavailable, scorers = LeagueAnswer.Unavailable) }
            showRecent(recent)
            return
        }
        // One question at a time (the provider allows a few a minute); what couldn't be asked is tried again a
        // minute later. A season the plan doesn't have stops here: the rest would be refused the same way.
        for (attempt in 0 until RETRIES) {
            if (attempt > 0) delay(60_000)
            val table = league.table(id, season)
            _state.update { it.copy(table = table) }
            if (table is LeagueAnswer.NotInPlan) {
                _state.update { it.copy(scorers = table) }
                showRecent(recent)
                return
            }
            if (_state.value.rounds.isEmpty()) {
                val rounds = league.rounds(id, season)
                val current = league.currentRound(id, season)
                val list = rounds.valueOrEmpty()
                if (list.isNotEmpty()) {
                    val cur = (current as? LeagueAnswer.Ok)?.value ?: recent.firstNotNullOfOrNull { it.round }
                    val idx = list.indexOf(cur).takeIf { it >= 0 } ?: 0
                    _state.update { it.copy(rounds = list, roundIndex = idx, currentRound = cur) }
                    loadRound(list[idx])
                } else if (rounds is LeagueAnswer.NotInPlan || current is LeagueAnswer.NotInPlan) showRecent(recent)
            }
            if (_state.value.scorers !is LeagueAnswer.Ok) _state.update { it.copy(scorers = league.scorers(id, season)) }
            val s = _state.value
            if (s.table is LeagueAnswer.Ok && s.scorers is LeagueAnswer.Ok && (s.rounds.isNotEmpty() || s.recent)) return
            if (attempt == 0 && s.rounds.isEmpty() && !s.recent) showRecent(recent)
        }
    }

    private fun <T> LeagueAnswer<List<T>>.valueOrEmpty(): List<T> = (this as? LeagueAnswer.Ok)?.value.orEmpty()

    /** The league's games yesterday, today and tomorrow, from the day lists (cached by the feed). */
    private suspend fun recentGames(today: LocalDate): List<Game> = (-1L..1L).flatMap { d ->
        val date = today.plusDays(d)
        if (!feed.covers(date)) emptyList() else runCatching { feed.day(date, zone, setOf(SportKind.FOOTBALL)) }.getOrDefault(emptyList())
    }.filter { it.competitionId == id }.distinctBy { it.id }.sortedBy { it.kickoffMs }

    private suspend fun loadRecent() = showRecent(recentGames(LocalDate.now(zone)))

    private suspend fun showRecent(games: List<Game>) {
        val items = gameChannels.items(profile.value, follows, games)
        _state.update { it.copy(recent = true, fixtures = items, fixturesLoading = false) }
    }

    private suspend fun loadRound(round: String) {
        val season = _state.value.season ?: return
        when (val a = league.roundGames(id, season, round)) {
            is LeagueAnswer.Ok -> {
                val items = gameChannels.items(profile.value, follows, a.value.sortedBy { it.kickoffMs })
                _state.update { if (it.round == round) it.copy(recent = false, fixtures = items, fixturesLoading = false) else it }
            }
            else -> _state.update { if (it.round == round) it.copy(fixtures = emptyList(), fixturesLoading = false) else it }
        }
    }

    /** CH±: the previous or next matchday. */
    fun round(delta: Int) {
        val s = _state.value
        if (s.rounds.isEmpty()) return
        val idx = (s.roundIndex + delta).coerceIn(0, s.rounds.lastIndex)
        if (idx == s.roundIndex) return
        _state.update { it.copy(roundIndex = idx, fixturesLoading = true, fixtures = emptyList()) }
        roundJob?.cancel()
        roundJob = viewModelScope.launch(Dispatchers.Default) { runCatching { loadRound(s.rounds[idx]) } }
    }

    /** The pill: follow the league (all games), then big games only, my teams only, and round again. */
    fun cycleFollow() = setFollow(when (_state.value.follow) {
        null -> FollowCatalog.byId(id)?.defaultMode ?: FollowMode.ALL
        FollowMode.ALL -> FollowMode.BIG_ONLY
        FollowMode.BIG_ONLY -> FollowMode.MY_TEAMS
        FollowMode.MY_TEAMS -> FollowMode.ALL
    })

    fun setFollow(mode: FollowMode?) {
        val pid = profile.value?.id ?: return
        viewModelScope.launch {
            if (mode == null) { db.teams().removeCompetition(pid, id); return@launch }
            val old = db.teams().competitionsOf(pid).firstOrNull { it.competitionId == id }
            db.teams().upsertCompetitions(listOf(old?.copy(mode = mode.name)
                ?: FollowedCompetitionEntity(pid, id, _state.value.name, mode.name, alerts = true, addedAtMs = System.currentTimeMillis())))
        }
    }

    /** Fixtures as the follow mode shows them: big games (and your teams) only, or your teams only. */
    fun shown(s: LeagueUiState): List<GameItem> = when (s.follow) {
        FollowMode.BIG_ONLY -> s.fixtures.filter { EventImportance.isBig(it.game) || mine(it.game, s) }
        FollowMode.MY_TEAMS -> s.fixtures.filter { mine(it.game, s) }
        else -> s.fixtures
    }

    fun mine(g: Game, s: LeagueUiState) = g.home.id in s.myTeams || g.away.id in s.myTeams

    fun watchGame(item: GameItem, channel: GameChannel) {
        liveSession.list = item.channels.map { it.channel }
        liveSession.listGroup = LiveGroup.Named(item.game.home.name + " – " + item.game.away.name)
        liveSession.focusKey = channel.channel.key
        gameWatch.follow(item.game)
    }

    private val _gameDetail = MutableStateFlow<Map<String, Game>>(emptyMap())
    val gameDetail: StateFlow<Map<String, Game>> = _gameDetail.asStateFlow()

    fun item(gameId: String): GameItem? = _state.value.fixtures.firstOrNull { it.game.id == gameId }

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
