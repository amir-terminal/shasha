package app.shasha.tv.playback

import app.shasha.core.sports.AlertFollows
import app.shasha.core.sports.AlertLevel
import app.shasha.core.sports.FollowMode
import app.shasha.core.sports.Follows
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.ScoreAlert
import app.shasha.core.sports.ScoreAlerts
import app.shasha.core.sports.SportsFeed
import app.shasha.tv.data.GameChannels
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.platform.SettingsRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** A toast to show (05-04): the alert, its game as of now and the channel Switch would play (null: none shows it). */
data class ScoreToast(val id: Long, val alert: ScoreAlert, val game: Game, val channel: LiveChannel?)

/**
 * Goal and full-time alerts for the active profile's followed teams and leagues (05-04 score toast), anywhere
 * in the app while it is open. Polls every [LIVE_POLL_MS] while one of the profile's games is on or about to
 * start, every [IDLE_POLL_MS] otherwise (DATA_SOURCES › sports). Settings › Goal alerts turns it off; kids
 * profiles never get alerts. No alert for the game on screen: the player already shows its score.
 */
@Singleton
class ScoreAlertEngine @Inject constructor(
    private val feed: SportsFeed,
    private val gameChannels: GameChannels,
    private val player: PlayerController,
    private val gameWatch: GameWatch,
    private val liveSession: LiveSession,
    private val settingsRepo: SettingsRepo,
    private val profileSession: ProfileSession,
    private val profiles: ProfileRepository,
    private val db: ShashaDatabase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ids = AtomicLong()

    /** Toasts waiting their turn; the first one is on screen. */
    private val _queue = MutableStateFlow<List<ScoreToast>>(emptyList())
    val current: StateFlow<ScoreToast?> get() = _current
    private val _current = MutableStateFlow<ScoreToast?>(null)

    private var previous: Map<String, Game> = emptyMap()
    private var follows = AlertFollows()
    private var forProfile: Long? = null
    private var loop: Job? = null
    @Volatile private var visible = false
    @Volatile private var alertsOn = false
    /** The Player page is on screen (the player keeps playing in the mini player when it isn't). */
    @Volatile var playerOnScreen = false

    /** The app is on screen (started): poll. */
    fun shown() {
        visible = true
        if (loop?.isActive == true) return
        loop = scope.launch {
            while (visible) {
                val pid = profileSession.activeId.value
                val next = runCatching { poll() }.getOrDefault(IDLE_POLL_MS)
                // Wait, but look again at once when another profile comes in (Who's watching).
                withTimeoutOrNull(next) { profileSession.activeId.first { it != pid } }
            }
        }
    }

    /** The app went to the background: stop, and forget the scores so coming back doesn't replay what was missed. */
    fun hidden() {
        visible = false
        loop?.cancel(); loop = null
        previous = emptyMap()
        _queue.value = emptyList(); _current.value = null
    }

    /** True when the score toast alerts this game's goals; Match day then leaves its banner out. */
    fun alertsGoals(g: Game): Boolean = visible && alertsOn && ScoreAlerts.level(g, follows) == AlertLevel.GOALS

    fun dismiss() {
        _queue.update { it.drop(1) }
        _current.value = _queue.value.firstOrNull()
    }

    /** Switch: the game's best channel full screen, with its score kept on screen. Returns its key for navigation. */
    suspend fun switchTo(t: ScoreToast): String? {
        // The alerts for this game that are still waiting are about what the viewer is about to see.
        _queue.update { q -> q.filterNot { it.game.id == t.game.id } }
        _current.value = _queue.value.firstOrNull()
        val c = t.channel ?: return null
        liveSession.focusKey = c.key
        withContext(Dispatchers.Main) {
            player.play(c, PlayMode.FULL)
            gameWatch.follow(t.game)
        }
        return c.key
    }

    /** One refresh; returns how long to wait before the next. */
    private suspend fun poll(): Long {
        val pid = profileSession.activeId.value ?: return IDLE_POLL_MS
        if (pid != forProfile) { forProfile = pid; previous = emptyMap() }
        val p = profiles.observe(pid).first() ?: return IDLE_POLL_MS
        alertsOn = !p.kids && settingsRepo.current().goalAlerts
        if (!alertsOn) { previous = emptyMap(); return IDLE_POLL_MS }
        val teams = db.teams().observe(pid).first()
        val comps = db.teams().observeCompetitions(pid).first()
        follows = AlertFollows(
            teams = teams.associate { t ->
                t.teamId to (runCatching { AlertLevel.valueOf(t.alertLevel) }.getOrNull() ?: if (t.alerts) AlertLevel.GOALS else AlertLevel.OFF)
            },
            competitions = comps.filter { it.alerts }.associate { it.competitionId to (runCatching { FollowMode.valueOf(it.mode) }.getOrNull() ?: FollowMode.ALL) },
        )
        if (follows.isEmpty) { previous = emptyMap(); return IDLE_POLL_MS }
        val now = System.currentTimeMillis()
        val all = feed.games(now - 6 * HOUR, now + 18 * HOUR)
        val mine = all.filter { ScoreAlerts.level(it, follows) != AlertLevel.OFF }
        val alerts = mine.flatMap { g -> ScoreAlerts.alerts(previous[g.id], g, follows).map { it to g } }
        // Finished games stay in the map until they leave the feed's window, so their whistle alerts only once.
        previous = mine.associateBy { it.id }

        val watching = watchingId()
        val fresh = alerts.filter { (_, g) -> g.id != watching }
        if (fresh.isNotEmpty()) {
            val chans = runCatching {
                val f = Follows(teams = follows.teams.keys, competitions = follows.competitions)
                gameChannels.items(p, f, fresh.map { it.second }.distinctBy { it.id }).associate { it.game.id to it.best?.channel }
            }.getOrDefault(emptyMap())
            val toasts = fresh.map { (a, g) -> ScoreToast(ids.incrementAndGet(), a, g, chans[g.id]) }
            _queue.update { (it + toasts).takeLast(QUEUE_MAX) }
            if (_current.value == null) _current.value = _queue.value.firstOrNull()
        }

        val busy = mine.any { it.status == GameStatus.LIVE || (it.status == GameStatus.SCHEDULED && it.kickoffMs - now <= SOON_MS) }
        return if (busy) LIVE_POLL_MS else IDLE_POLL_MS
    }

    /** The game on screen: the Player page shows a channel that it keeps this game's score for. */
    private fun watchingId(): String? {
        val s = player.state.value
        if (!playerOnScreen || s.channel == null || s.mode != PlayMode.FULL || s.replay != null) return null
        return gameWatch.game.value?.id
    }

    private companion object {
        const val LIVE_POLL_MS = 30_000L
        const val IDLE_POLL_MS = 5 * 60_000L
        const val SOON_MS = 15 * 60_000L
        const val HOUR = 60 * 60_000L
        const val QUEUE_MAX = 4
    }
}
