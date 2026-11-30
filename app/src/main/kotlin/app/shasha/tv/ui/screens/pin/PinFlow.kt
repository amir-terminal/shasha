package app.shasha.tv.ui.screens.pin

import app.shasha.core.security.PinOutcome
import app.shasha.core.security.PinPolicy
import app.shasha.tv.data.PinRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.ProfileEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why the PIN pad is open. */
sealed interface PinMode {
    /** 02-04: the profile's own PIN; success shows "Unlocked" and keeps the profile open for 4 h. */
    data class Unlock(val profile: ProfileEntity) : PinMode
    /** Before editing a locked profile: its own PIN or the owner's. */
    data class Edit(val profile: ProfileEntity, val ownerId: Long?) : PinMode
    /** The owner's PIN (turning off a kids profile's limits). */
    data class Owner(val owner: ProfileEntity) : PinMode
    /** Choose a new PIN for [name], then type it again. */
    data class Choose(val name: String, val first: String? = null, val mismatch: Boolean = false) : PinMode
}

/** What the pad shows. [message] is a wrong-PIN or cooldown line; [coolUntilMs] > now blocks input. */
data class PinUi(
    val mode: PinMode,
    val entered: String = "",
    val wrongTriesLeft: Int? = null,
    val coolUntilMs: Long = 0,
    val unlocked: Boolean = false,
    val checking: Boolean = false,
)

/**
 * The PIN pad's logic, shared by Who's watching and Edit profile. [start] opens it; the callback gets
 * the chosen PIN (Choose) or "" (other modes) on success. Back calls [cancel]. PINs are never logged.
 */
class PinFlow(
    private val scope: CoroutineScope,
    private val pins: PinRepository,
    private val session: ProfileSession,
) {
    private val _ui = MutableStateFlow<PinUi?>(null)
    val ui: StateFlow<PinUi?> = _ui.asStateFlow()

    private var onDone: (String) -> Unit = {}
    private var ticker: Job? = null

    fun start(mode: PinMode, onSuccess: (String) -> Unit) {
        onDone = onSuccess
        _ui.value = PinUi(mode)
        val guardId = guardId(mode) ?: return
        scope.launch {
            val g = pins.guard(guardId)
            if (g.coolingUntil(System.currentTimeMillis()) != null) {
                _ui.update { it?.copy(coolUntilMs = g.cooldownUntilMs) }
                tick()
            }
        }
    }

    fun cancel() {
        ticker?.cancel()
        _ui.value = null
    }

    fun digit(d: Int) {
        val u = _ui.value ?: return
        if (u.unlocked || u.checking || u.coolUntilMs > System.currentTimeMillis() || u.entered.length >= PinPolicy.LENGTH) return
        val entered = u.entered + d.toString()
        _ui.value = u.copy(entered = entered, wrongTriesLeft = if (entered.length == 1) null else u.wrongTriesLeft)
        if (entered.length == PinPolicy.LENGTH) submit(entered)
    }

    fun delete() = _ui.update { it?.takeIf { !it.checking }?.copy(entered = it.entered.dropLast(1)) ?: it }
    fun clear() = _ui.update { it?.takeIf { !it.checking }?.copy(entered = "") ?: it }

    /** "Lock again" on the Unlocked state: locks the profile and asks again. */
    fun lockAgain() {
        val u = _ui.value ?: return
        val mode = u.mode as? PinMode.Unlock ?: return
        session.lock(mode.profile.id)
        _ui.value = PinUi(mode)
    }

    /** "Continue" on the Unlocked state. */
    fun proceed() {
        if (_ui.value?.unlocked != true) return
        finish("")
    }

    private fun submit(pin: String) {
        val u = _ui.value ?: return
        when (val mode = u.mode) {
            is PinMode.Choose -> when {
                mode.first == null -> _ui.value = PinUi(mode.copy(first = pin, mismatch = false))
                mode.first == pin -> finish(pin)
                else -> _ui.value = PinUi(PinMode.Choose(mode.name, first = null, mismatch = true))
            }
            else -> check(mode, pin)
        }
    }

    private fun check(mode: PinMode, pin: String) {
        _ui.update { it?.copy(checking = true) }
        scope.launch {
            val outcome = when (mode) {
                is PinMode.Unlock -> pins.verify(mode.profile.id, pin)
                is PinMode.Edit -> pins.verify(mode.profile.id, pin, alsoAccept = listOfNotNull(mode.ownerId))
                is PinMode.Owner -> pins.verify(mode.owner.id, pin)
                is PinMode.Choose -> return@launch
            }
            when (outcome) {
                is PinOutcome.Unlocked -> if (mode is PinMode.Unlock) {
                    session.unlock(mode.profile.id, outcome.untilMs)
                    _ui.update { it?.copy(entered = "", checking = false, unlocked = true) }
                } else {
                    finish("")
                }
                is PinOutcome.Wrong -> _ui.update { it?.copy(entered = "", checking = false, wrongTriesLeft = outcome.triesLeft) }
                is PinOutcome.CoolingDown -> {
                    _ui.update { it?.copy(entered = "", checking = false, wrongTriesLeft = null, coolUntilMs = outcome.untilMs) }
                    tick()
                }
            }
        }
    }

    /** Ends the wait when it runs out (the screen draws its own countdown). */
    private fun tick() {
        ticker?.cancel()
        ticker = scope.launch {
            val until = _ui.value?.coolUntilMs ?: return@launch
            delay((until - System.currentTimeMillis()).coerceAtLeast(0))
            _ui.update { it?.copy(coolUntilMs = 0) }
        }
    }

    private fun finish(result: String) {
        ticker?.cancel()
        _ui.value = null
        onDone(result)
    }

    private fun guardId(mode: PinMode): Long? = when (mode) {
        is PinMode.Unlock -> mode.profile.id
        is PinMode.Edit -> mode.profile.id
        is PinMode.Owner -> mode.owner.id
        is PinMode.Choose -> null
    }
}
