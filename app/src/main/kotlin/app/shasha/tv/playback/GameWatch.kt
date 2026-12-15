package app.shasha.tv.playback

import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.SportsFeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The game the viewer chose to watch. The player keeps its score on screen whatever channel is playing, so
 * switching between the channels that show it (or anything else) never loses the score. It refreshes from
 * the feed every [REFRESH_MS] and goes away [AFTER_FT_MS] after full time, or when the viewer hides it.
 */
@Singleton
class GameWatch @Inject constructor(
    private val feed: SportsFeed,
    private val db: app.shasha.tv.data.db.ShashaDatabase,
    private val profiles: app.shasha.tv.data.ProfileSession,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _game = MutableStateFlow<Game?>(null)
    val game: StateFlow<Game?> = _game.asStateFlow()
    private var job: Job? = null

    fun follow(game: Game) {
        _game.value = game
        // Counted for the Team page's "You watched" (once per game and profile).
        profiles.activeId.value?.let { pid ->
            scope.launch { runCatching { db.teams().putWatched(app.shasha.tv.data.db.WatchedGameEntity(pid, game.id, game.home.id, game.away.id, game.kickoffMs, System.currentTimeMillis())) } }
        }
        job?.cancel()
        job = scope.launch {
            while (true) {
                val cur = _game.value ?: break
                if (cur.status == GameStatus.FINISHED) { delay(AFTER_FT_MS); _game.value = null; break }
                // The feed decides how often it really asks the provider (it has a daily allowance).
                runCatching { feed.game(cur.id) }.getOrNull()?.let { fresh -> if (_game.value?.id == fresh.id) _game.value = fresh }
                delay(REFRESH_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        _game.value = null
    }

    private companion object {
        const val REFRESH_MS = 30_000L
        const val AFTER_FT_MS = 2 * 60_000L
    }
}
