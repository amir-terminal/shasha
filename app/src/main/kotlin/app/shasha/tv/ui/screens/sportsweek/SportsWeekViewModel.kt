package app.shasha.tv.ui.screens.sportsweek

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.FollowMode
import app.shasha.core.sports.Follows
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.SportsFeed
import app.shasha.core.sports.SportsWeek
import app.shasha.core.sports.WeekBoard
import app.shasha.core.sports.dayBounds
import app.shasha.tv.data.ChannelIndexer
import app.shasha.tv.data.GameChannels
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.ProgrammeKey
import app.shasha.tv.data.ReplayRepository
import app.shasha.tv.data.db.FollowedCompetitionEntity
import app.shasha.tv.data.db.FollowedTeamEntity
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ReminderEntity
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

data class SportsWeekUiState(
    val loading: Boolean = true,
    val kids: Boolean = false,
    /** The profile follows nothing yet: the board would be empty. */
    val followsNothing: Boolean = false,
    val board: WeekBoard? = null,
    val items: Map<String, GameItem> = emptyMap(),
    val today: LocalDate = LocalDate.now(),
    /** Days (from today) the sports plan doesn't show: the free plan stops at tomorrow. */
    val outOfPlan: Set<Int> = emptySet(),
)

/** What Remind me did, for the line under the title. */
enum class WeekMessage { REMINDER_ON, REMINDER_OFF, NO_CHANNEL }

/**
 * "Your week in sport" (6.2): today and the next six days of what the profile follows. Today comes from the
 * list Home keeps; the other six days are asked once each for the followed sports (cached by the feed).
 * Remind me puts a reminder on the game's best channel at kick-off, as the guide's Blue does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SportsWeekViewModel @Inject constructor(
    private val feed: SportsFeed,
    private val db: ShashaDatabase,
    private val gameChannels: GameChannels,
    private val liveSession: LiveSession,
    private val gameWatch: GameWatch,
    replays: ReplayRepository,
    indexer: ChannelIndexer,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
    settingsRepo: SettingsRepo,
) : ViewModel() {
    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val reminders: StateFlow<Set<ProgrammeKey>> = profileSession.activeId.flatMapLatest { replays.reminders(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _state = MutableStateFlow(SportsWeekUiState())
    val state: StateFlow<SportsWeekUiState> = _state.asStateFlow()

    private val _message = MutableStateFlow<Pair<WeekMessage, Long>?>(null)
    /** What Remind me just did, with when (so the same message twice shows again). */
    val message: StateFlow<Pair<WeekMessage, Long>?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    private data class Inputs(val p: ProfileEntity?, val follows: Follows, val version: Int)
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            profile.flatMapLatest { p ->
                val teams = p?.let { db.teams().observe(it.id) } ?: flowOf(emptyList())
                val comps = p?.let { db.teams().observeCompetitions(it.id) } ?: flowOf(emptyList())
                combine(teams, comps, indexer.version) { t, c, v -> Inputs(p, followsOf(t, c), v) }
            }.distinctUntilChanged().collect { i ->
                loadJob?.cancel()
                loadJob = viewModelScope.launch(Dispatchers.Default) { runCatching { load(i) } }
            }
        }
    }

    private suspend fun load(i: Inputs) {
        val p = i.p
        if (p?.kids == true) { _state.update { it.copy(loading = false, kids = true) }; return }
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        if (i.follows.isEmpty) {
            _state.update { SportsWeekUiState(loading = false, followsNothing = true, today = today) }
            return
        }
        val kinds = FollowCatalog.sports(i.follows.teams.mapNotNull(FollowCatalog::sportOfId), i.follows.competitions.keys).toSet()
        val (start, end) = dayBounds(today, zone)
        val todayGames = feed.games(start, end).filter { it.kickoffMs >= start || it.status == GameStatus.LIVE }
        val byDay = HashMap<Int, List<Game>>().apply { put(0, todayGames) }
        publish(p, i.follows, today, zone, byDay)
        // The other six days one at a time (the provider allows a few requests a minute), filling the board as
        // they come; a day that couldn't be asked is tried again a minute later, a few times.
        repeat(RETRIES) { round ->
            if (round > 0) delay(60_000)
            var changed = false
            for (d in 1 until SportsWeek.DAYS) {
                if (byDay[d]?.isNotEmpty() == true || !feed.covers(today.plusDays(d.toLong()))) continue
                val got = runCatching { feed.day(today.plusDays(d.toLong()), zone, kinds) }.getOrDefault(emptyList())
                if (got.isNotEmpty() || byDay[d] == null) { byDay[d] = got; changed = true }
            }
            if (changed || round == 0) publish(p, i.follows, today, zone, byDay)
            if ((1 until SportsWeek.DAYS).all { byDay[it]?.isNotEmpty() == true || !feed.covers(today.plusDays(it.toLong())) }) return
        }
    }

    private suspend fun publish(p: ProfileEntity?, f: Follows, today: LocalDate, zone: ZoneId, byDay: Map<Int, List<Game>>) {
        val board = SportsWeek.build(byDay.values.flatten(), f, today, zone)
        val known = _state.value.items
        val missing = board.days.flatMap { d -> d.events.map { it.game } }.filter { it.id !in known }
        val items = known + gameChannels.items(p, f, missing).associateBy { it.game.id }
        val all = board.days.flatMap { d -> d.events.map { it.game } }.associate { g -> g.id to (items[g.id]?.copy(game = g) ?: GameItem(g, emptyList(), true)) }
        val outOfPlan = (1 until SportsWeek.DAYS).filterTo(HashSet()) { !feed.covers(today.plusDays(it.toLong())) }
        _state.update { SportsWeekUiState(loading = false, board = board, items = all, today = today, outOfPlan = outOfPlan) }
    }

    fun reminderKey(item: GameItem): ProgrammeKey? = item.best?.let { ProgrammeKey(it.channel.key, item.game.kickoffMs) }

    /** Blue: a reminder on the game's best channel a minute before kick-off, or off again. */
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

    /** Play [channel] for [item]; ▲▼ and CH± in the player switch between the game's channels. */
    fun watchGame(item: GameItem, channel: GameChannel) {
        liveSession.list = item.channels.map { it.channel }
        liveSession.listGroup = LiveGroup.Named(item.game.home.name + " – " + item.game.away.name)
        liveSession.focusKey = channel.channel.key
        gameWatch.follow(item.game)
    }

    private val _gameDetail = MutableStateFlow<Map<String, Game>>(emptyMap())
    val gameDetail: StateFlow<Map<String, Game>> = _gameDetail.asStateFlow()

    /** Events and stats for a game that has started, when its panel opens. */
    fun loadGame(id: String) {
        val g = _state.value.items[id]?.game ?: return
        if (g.status == GameStatus.SCHEDULED) return
        viewModelScope.launch { runCatching { feed.game(id) }.getOrNull()?.let { d -> _gameDetail.update { it + (id to d) } } }
    }

    fun pausedUntil(id: String): Long? = _state.value.items[id]?.game?.sport?.let(feed::resumeAtFor)

    private fun followsOf(teams: List<FollowedTeamEntity>, comps: List<FollowedCompetitionEntity>) = Follows(
        teams = teams.mapTo(HashSet()) { it.teamId },
        competitions = comps.associate { it.competitionId to (runCatching { FollowMode.valueOf(it.mode) }.getOrNull() ?: FollowMode.ALL) },
        pinnedTeam = teams.firstOrNull { it.pinned }?.teamId,
    )

    private companion object {
        const val RETRIES = 4
    }
}
