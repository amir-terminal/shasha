package app.shasha.tv.playback

import app.shasha.core.sports.FollowMode
import app.shasha.core.sports.Follows
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.MatchDayRules
import app.shasha.core.sports.MatchMoment
import app.shasha.core.sports.MomentOutcome
import app.shasha.core.sports.SportsFeed
import app.shasha.tv.data.GameChannels
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.ui.screens.vod.GameItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** One line of "What happened": a moment, what Match day did, and the channel it switched to. */
data class MatchDayLog(
    val moment: MatchMoment,
    val game: Game,
    val outcome: MomentOutcome,
    val atMs: Long,
    /** The channel switched to; set for [MomentOutcome.SWITCH]. */
    val channel: String? = null,
    /** Seconds on the other game before going back; null while still there or when the viewer stayed. */
    val backAfterS: Int? = null,
    /** A switch was due but no channel shows the game. */
    val noChannel: Boolean = false,
)

/** What the player shows over the picture for a moment, or after going back. */
data class MatchDayBanner(
    val log: MatchDayLog,
    /** Set once the TV went back: what it went back to. */
    val back: Game? = null,
    /** Where a switch goes back to ("Home – Away" or the channel), and when. */
    val returnTo: String? = null,
    val returnAtMs: Long? = null,
    val id: Long = System.nanoTime(),
)

private fun label(g: Game?, c: LiveChannel) = g?.let { "${it.home.name} – ${it.away.name}" } ?: c.name

/** An automatic switch in progress: where it came from, so the TV can go back. */
private data class Away(val from: LiveChannel, val fromGame: Game?, val to: LiveChannel, val atMs: Long, val logAtMs: Long)

/**
 * Match day (6.14): while a followed game plays full screen, refreshes the followed games every
 * [POLL_MS], turns what changed into moments ([MatchDayRules.moments]) and decides each one
 * ([MatchDayRules.decide]). A switch plays the other game's best channel and goes back after the replay
 * unless the viewer changed channel meanwhile. Also keeps the screen's list (priority order, the viewer's own
 * order and "not today" games) and the day's log. The order and "not today" last until the day changes.
 */
@Singleton
class MatchDayEngine @Inject constructor(
    private val feed: SportsFeed,
    private val gameChannels: GameChannels,
    private val player: PlayerController,
    private val gameWatch: GameWatch,
    private val settingsRepo: SettingsRepo,
    private val profileSession: ProfileSession,
    private val profiles: ProfileRepository,
    private val db: ShashaDatabase,
    private val scoreAlerts: ScoreAlertEngine,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _games = MutableStateFlow<List<GameItem>>(emptyList())
    /** Followed games of the day that aren't over, in priority order (without the ones set aside today). */
    val games: StateFlow<List<GameItem>> = _games.asStateFlow()

    private val _log = MutableStateFlow<List<MatchDayLog>>(emptyList())
    val log: StateFlow<List<MatchDayLog>> = _log.asStateFlow()

    private val _banner = MutableStateFlow<MatchDayBanner?>(null)
    val banner: StateFlow<MatchDayBanner?> = _banner.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    /** The viewer's own order (game ids) and games set aside for today; both reset when the day changes. */
    private val order = MutableStateFlow<List<String>>(emptyList())
    private val notToday = MutableStateFlow<Set<String>>(emptySet())
    private var day: LocalDate? = null

    private var previous: Map<String, Game> = emptyMap()
    private var channelCache: Pair<Set<String>, Map<String, GameItem>>? = null
    private var lastSwitchMs: Long? = null
    private var away: Away? = null
    private var returnJob: Job? = null
    private var loop: Job? = null
    private val screens = AtomicInteger(0)

    /**
     * The followed game the player plays full screen and keeps the score of (the Match day screen's Now watching).
     * Switching decisions use it only while the Player page is shown ([PlayerController.pageShown]).
     */
    fun watchingId(): String? {
        val s = player.state.value
        if (s.channel == null || s.mode != PlayMode.FULL || s.replay != null) return null
        return gameWatch.game.value?.id?.takeIf { id -> _games.value.any { it.game.id == id } }
    }

    /** Called by the player and the Match day screen: polling runs while either is shown. */
    fun start() {
        if (loop?.isActive == true) return
        loop = scope.launch {
            while (true) {
                val s = player.state.value
                if (screens.get() > 0 || (player.pageShown && s.channel != null && s.mode == PlayMode.FULL)) runCatching { poll() }
                delay(POLL_MS)
            }
        }
    }

    fun screenShown() { screens.incrementAndGet(); start(); scope.launch { runCatching { poll() } } }
    fun screenHidden() { screens.decrementAndGet() }

    fun moveUp(id: String) = move(id, -1)
    fun moveDown(id: String) = move(id, +1)

    private fun move(id: String, delta: Int) {
        val ids = _games.value.map { it.game.id }.toMutableList()
        val i = ids.indexOf(id)
        val j = i + delta
        if (i < 0 || j !in ids.indices) return
        ids.add(j, ids.removeAt(i))
        order.value = ids
        _games.update { list -> ids.mapNotNull { x -> list.firstOrNull { it.game.id == x } } }
    }

    /** X / Hold OK › Not today: the game leaves the list and never switches today. */
    fun setAside(id: String) {
        notToday.update { it + id }
        _games.update { list -> list.filterNot { it.game.id == id } }
    }

    /** Watch this game: its best channel, with its score kept on screen. */
    fun watch(item: GameItem): LiveChannel? {
        val best = item.best ?: return null
        gameWatch.follow(item.game)
        return best.channel
    }

    private suspend fun poll() {
        val pid = profileSession.activeId.value ?: return
        val p = profiles.observe(pid).first() ?: return
        if (p.kids) { _games.value = emptyList(); _loading.value = false; return }
        val now = System.currentTimeMillis()
        val today = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
        if (day != today) { day = today; order.value = emptyList(); notToday.value = emptySet(); _log.value = emptyList() }
        val teams = db.teams().observe(pid).first()
        val comps = db.teams().observeCompetitions(pid).first()
        val follows = Follows(
            teams = teams.mapTo(HashSet()) { it.teamId },
            competitions = comps.associate { it.competitionId to (runCatching { FollowMode.valueOf(it.mode) }.getOrNull() ?: FollowMode.ALL) },
            pinnedTeam = teams.firstOrNull { it.pinned }?.teamId,
        )
        val all = feed.games(now - 6 * HOUR, now + 18 * HOUR)
        val ranked = MatchDayRules.priority(all, follows, order.value, now).filter { it.id !in notToday.value }
        val items = withChannels(p, follows, ranked)
        _games.value = items
        _loading.value = false

        // Moments since the last refresh, for every followed game (set-aside ones included: they still alert).
        val followed = all.filter { it.status != GameStatus.FINISHED && app.shasha.core.sports.EventImportance.followed(it, follows) }
        val moments = followed.flatMap { g -> MatchDayRules.moments(previous[g.id], g) }
        previous = followed.associateBy { it.id }
        if (moments.isEmpty()) return
        val byId = followed.associateBy { it.id }
        val settings = settingsRepo.current().matchDay
        // Only on the Player page: elsewhere the channel plays on unseen (mini player, Match day screen), so a switch
        // would change what the viewer isn't looking at and Back would no longer lead where they came from.
        val onScreen = if (player.pageShown) watchingId() else null
        val decided = MatchDayRules.decide(moments, byId, items.map { it.game.id }, onScreen, settings, now, lastSwitchMs)
        for ((m, outcome) in decided) {
            val g = byId[m.gameId] ?: continue
            val switchTo = if (outcome == MomentOutcome.SWITCH && m.gameId !in notToday.value) items.firstOrNull { it.game.id == m.gameId } else null
            val entry = if (outcome == MomentOutcome.SWITCH && switchTo?.best == null) MatchDayLog(m, g, MomentOutcome.ALERT, now, noChannel = true)
            else MatchDayLog(m, g, outcome, now, channel = switchTo?.best?.channel?.name)
            _log.update { (listOf(entry) + it).take(LOG_MAX) }
            if (entry.outcome == MomentOutcome.SWITCH && switchTo != null) switchTo(switchTo, entry, settings.returnAfterMs)
            // A goal the score toast already alerts (the team's goal alerts are on) needs no banner too.
            else if (entry.outcome != MomentOutcome.WATCHING && !(m.trigger in GOALS && scoreAlerts.alertsGoals(g))) _banner.value = MatchDayBanner(entry)
        }
    }

    /** Channels for each game; worked out again only when the list of games changes or every [CHANNELS_MS]. */
    private suspend fun withChannels(p: app.shasha.tv.data.db.ProfileEntity, follows: Follows, games: List<Game>): List<GameItem> {
        val ids = games.mapTo(HashSet()) { it.id }
        val cached = channelCache?.takeIf { it.first == ids && System.currentTimeMillis() - cachedAt < CHANNELS_MS }
        val byId = cached?.second ?: gameChannels.items(p, follows, games).associateBy { it.game.id }.also {
            channelCache = ids to it; cachedAt = System.currentTimeMillis()
        }
        return games.mapNotNull { g -> byId[g.id]?.copy(game = g) }
    }
    private var cachedAt = 0L

    private suspend fun switchTo(item: GameItem, entry: MatchDayLog, returnAfterMs: Long) {
        val from = player.state.value.channel ?: return
        val to = item.best?.channel ?: return
        val fromGame = gameWatch.game.value
        lastSwitchMs = entry.atMs
        away = Away(from, fromGame, to, System.currentTimeMillis(), entry.atMs)
        withContext(Dispatchers.Main) {
            player.play(to, PlayMode.FULL)
            gameWatch.follow(item.game)
        }
        _banner.value = MatchDayBanner(entry, returnTo = label(fromGame, from), returnAtMs = System.currentTimeMillis() + returnAfterMs)
        returnJob?.cancel()
        returnJob = scope.launch {
            delay(returnAfterMs)
            val a = away ?: return@launch
            away = null
            // The viewer changed channel meanwhile: they chose to stay somewhere, so don't pull them back.
            if (player.state.value.channel?.key != a.to.key) return@launch
            withContext(Dispatchers.Main) {
                player.play(a.from, PlayMode.FULL)
                a.fromGame?.let(gameWatch::follow)
            }
            val secs = ((System.currentTimeMillis() - a.atMs) / 1000).toInt()
            _log.update { list -> list.map { if (it.atMs == a.logAtMs && it.outcome == MomentOutcome.SWITCH) it.copy(backAfterS = secs) else it } }
            _log.value.firstOrNull { it.atMs == a.logAtMs }?.let { _banner.value = MatchDayBanner(it, back = a.fromGame, returnTo = label(a.fromGame, a.from)) }
        }
    }

    private companion object {
        const val POLL_MS = 30_000L
        const val CHANNELS_MS = 10 * 60_000L
        const val HOUR = 60 * 60_000L
        const val LOG_MAX = 20
        val GOALS = setOf(app.shasha.core.sports.SwitchTrigger.GOAL, app.shasha.core.sports.SwitchTrigger.PENALTY)
    }
}
