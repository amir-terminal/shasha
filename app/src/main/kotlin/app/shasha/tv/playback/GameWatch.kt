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
class GameWatch @Inject constructor(private val feed: SportsFeed) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _game = MutableStateFlow<Game?>(null)
    val game: StateFlow<Game?> = _game.asStateFlow()
    private var job: Job? = null

    fun follow(game: Game) {
        _game.value = game
        job?.cancel()
        job = scope.launch {
            while (true) {
                val cur = _game.value ?: break
                if (cur.status == GameStatus.FINISHED) { delay(AFTER_FT_MS); _game.value = null; break }
                delay(REFRESH_MS)
                val now = System.currentTimeMillis()
                runCatching { feed.games(now - 12 * HOUR, now + 18 * HOUR) }.getOrNull()
                    ?.firstOrNull { it.id == cur.id }?.let { fresh -> if (_game.value?.id == fresh.id) _game.value = fresh }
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
        const val HOUR = 60 * 60_000L
    }
}
