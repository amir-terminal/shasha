package app.shasha.tv.platform.cast

import app.shasha.core.cast.PhoneEvent
import app.shasha.core.cast.PhoneForm
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Between [CastServer] and the screens. A screen publishes the [PhoneForm] the phone should draw and gets the
 * phone's events back; the last screen to publish is the one the phone sees. A focused [TvTextField] registers
 * itself so CASTING `text` messages fill it. Every method is called on the main thread.
 */
@Singleton
class PhoneLink @Inject constructor() {

    /** What the QR code and the code next to it show; null until the server is listening. */
    data class Pairing(val url: String, val code: String)

    private val _pairing = MutableStateFlow<Pairing?>(null)
    val pairing: StateFlow<Pairing?> = _pairing.asStateFlow()

    /** Phones connected right now. */
    private val _phones = MutableStateFlow(0)
    val phones: StateFlow<Int> = _phones.asStateFlow()

    private class Entry(val owner: Any, var form: PhoneForm, var onEvent: (PhoneEvent) -> Unit)

    private val entries = ArrayList<Entry>()
    private val _form = MutableStateFlow<PhoneForm?>(null)

    /** The form on top, or null (the phone then shows its keyboard-and-arrows remote). */
    val form: StateFlow<PhoneForm?> = _form.asStateFlow()

    private val _keys = MutableSharedFlow<PhoneEvent.Key>(extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Remote keys from the phone; MainActivity sends them through its key handling. */
    val keys: SharedFlow<PhoneEvent.Key> = _keys.asSharedFlow()

    private var textTarget: Pair<Any, (String) -> Unit>? = null

    internal fun setPairing(p: Pairing?) { _pairing.value = p }
    internal fun setPhones(n: Int) { _phones.value = n }

    fun publish(owner: Any, form: PhoneForm, onEvent: (PhoneEvent) -> Unit) {
        val existing = entries.firstOrNull { it.owner === owner }
        if (existing != null) { existing.form = form; existing.onEvent = onEvent } else entries += Entry(owner, form, onEvent)
        _form.value = entries.last().form
    }

    fun withdraw(owner: Any) {
        entries.removeAll { it.owner === owner }
        _form.value = entries.lastOrNull()?.form
    }

    fun focusText(owner: Any, onText: (String) -> Unit) { textTarget = owner to onText }

    fun blurText(owner: Any) { if (textTarget?.first === owner) textTarget = null }

    /** An event from a paired phone. */
    fun deliver(event: PhoneEvent) {
        when (event) {
            is PhoneEvent.Key -> _keys.tryEmit(event)
            is PhoneEvent.Text -> textTarget?.second?.invoke(event.text) ?: entries.lastOrNull()?.onEvent?.invoke(event)
            else -> entries.lastOrNull()?.onEvent?.invoke(event)
        }
    }
}
