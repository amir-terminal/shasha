package app.shasha.tv.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.service.GuideGrid
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.LiveSession
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.ReplayRepository
import app.shasha.tv.data.db.ReminderEntity
import app.shasha.tv.playback.PlayMode
import app.shasha.tv.playback.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Reminders set in the TV guide: while the app is open, the active profile's next reminder shows a
 * minute before the programme starts (decided for M6: no system notification).
 */
@HiltViewModel
class ReminderViewModel @Inject constructor(
    private val session: ProfileSession,
    private val replays: ReplayRepository,
    private val live: LiveRepository,
    private val liveSession: LiveSession,
    private val player: PlayerController,
) : ViewModel() {
    private val _current = MutableStateFlow<ReminderEntity?>(null)
    val current: StateFlow<ReminderEntity?> = _current.asStateFlow()

    val hasProfile: Boolean get() = session.activeId.value != null

    init {
        viewModelScope.launch {
            var lastPrune = 0L
            while (true) {
                val now = System.currentTimeMillis()
                val pid = session.activeId.value
                if (pid != null && _current.value == null) {
                    runCatching { replays.due(pid, now, AHEAD_MS).firstOrNull() }.getOrNull()?.let { r ->
                        replays.markNotified(r)
                        _current.value = r
                    }
                }
                if (now - lastPrune > GuideGrid.DAY_MS) {
                    runCatching { replays.pruneProgress(now - 8 * GuideGrid.DAY_MS) }
                    lastPrune = now
                }
                delay(CHECK_EVERY_MS)
            }
        }
    }

    fun dismiss() { _current.value = null }

    /** Watch: the channel full screen. Returns its key for navigation, or null if it is gone. */
    suspend fun watch(): String? {
        val r = _current.value ?: return null
        _current.value = null
        val c = live.channel(r.channelKey) ?: return null
        liveSession.focusKey = c.key
        player.play(c, PlayMode.FULL)
        return c.key
    }

    private companion object {
        const val AHEAD_MS = 60_000L
        const val CHECK_EVERY_MS = 15_000L
    }
}
