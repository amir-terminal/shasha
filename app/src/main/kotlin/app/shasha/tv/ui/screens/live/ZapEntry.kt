package app.shasha.tv.ui.screens.live

import app.shasha.core.service.QuickZap
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.db.ProfileEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Number keys (05-04): up to 3 digits; the channel opens [QuickZap.COMMIT_AFTER_MS] after the last
 * digit, or at once on OK. Shared by Live TV and the player.
 */
class ZapEntry(
    private val scope: CoroutineScope,
    private val live: LiveRepository,
    private val profile: () -> ProfileEntity?,
    private val onCommit: (LiveChannel) -> Unit,
) {
    private val _digits = MutableStateFlow("")
    val digits: StateFlow<String> = _digits.asStateFlow()
    private val _matches = MutableStateFlow<List<LiveChannel>>(emptyList())
    val matches: StateFlow<List<LiveChannel>> = _matches.asStateFlow()
    private var job: Job? = null

    val active: Boolean get() = _digits.value.isNotEmpty()

    fun type(digit: Int) {
        val entered = QuickZap.type(_digits.value, digit)
        _digits.value = entered
        job?.cancel()
        job = scope.launch {
            _matches.value = live.byNumber(entered, profile())
            delay(QuickZap.COMMIT_AFTER_MS)
            finish(entered, _matches.value)
        }
    }

    /** OK: opens the exact number, else the closest match; nothing when no channel matches. */
    fun commit() {
        val entered = _digits.value
        if (entered.isEmpty()) return
        job?.cancel()
        job = scope.launch { finish(entered, live.byNumber(entered, profile())) }
    }

    private fun finish(entered: String, matches: List<LiveChannel>) {
        val target = QuickZap.target(entered, matches.map { it.number })?.let { n -> matches.firstOrNull { it.number == n } }
        _digits.value = ""
        _matches.value = emptyList()
        target?.let(onCommit)
    }

    fun cancel() {
        job?.cancel()
        _digits.value = ""
        _matches.value = emptyList()
    }
}
