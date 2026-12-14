package app.shasha.core.cast

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * What the TV shows the phone companion: a form the phone draws with its own controls, worded by the TV in the
 * app's language. Each setup step (and Welcome) describes itself this way, so the phone can do every step
 * ("Set up from my phone", 01-01). Secrets are never echoed: a filled password comes back as [PhoneField.filled].
 */
@Serializable
data class PhoneForm(
    /** "welcome", "setup" or "remote" (no form of its own: the phone shows a keyboard and arrows). */
    val screen: String,
    val lang: String = "en",
    val rtl: Boolean = false,
    val tvName: String = "",
    /** Step n of [steps]; 0 when not a setup step. */
    val step: Int = 0,
    val steps: Int = 0,
    val stepLabel: String = "",
    /** Every step's name in order, for the phone's progress bar and Welcome's outline. */
    val stepLabels: List<String> = emptyList(),
    val kicker: String = "",
    val title: String = "",
    val body: String = "",
    val fields: List<PhoneField> = emptyList(),
    val actions: List<PhoneAction> = emptyList(),
    val status: PhoneStatus? = null,
)

@Serializable
enum class FieldKind {
    @SerialName("text") TEXT,
    @SerialName("url") URL,
    @SerialName("email") EMAIL,
    @SerialName("password") PASSWORD,
    /** One of [PhoneField.options]; value = the option id. */
    @SerialName("choice") CHOICE,
    /** Several of [PhoneField.options]; [PhoneField.selected] lists the ids that are on. */
    @SerialName("multi") MULTI,
    /** On/off; value "true" / "false". */
    @SerialName("toggle") TOGGLE,
    /** Text only (a hint such as "Pick the file on the TV"). */
    @SerialName("note") NOTE,
}

@Serializable
data class PhoneField(
    val id: String,
    val kind: FieldKind,
    val label: String,
    val sub: String = "",
    val value: String = "",
    /** A secret field that has a value on the TV (the value itself is not sent). */
    val filled: Boolean = false,
    val placeholder: String = "",
    val options: List<PhoneOption> = emptyList(),
    val selected: List<String> = emptyList(),
    /** Fields with the same non-empty group share one card titled with it (one card per profile, say). */
    val group: String = "",
)

@Serializable
data class PhoneOption(val id: String, val label: String, val sub: String = "")

@Serializable
data class PhoneAction(val id: String, val label: String, val primary: Boolean = false, val enabled: Boolean = true)

@Serializable
data class PhoneStatus(val text: String, val tone: String = "info") {
    companion object {
        const val INFO = "info"
        const val OK = "ok"
        const val WARN = "warn"
        const val BUSY = "busy"
    }
}

/** Common action ids. */
object PhoneActions {
    const val BACK = "back"
    const val NEXT = "next"
    const val SKIP = "skip"
}

/** A message from the phone, after the WebSocket `hello`. */
sealed interface PhoneEvent {
    /** A field changed: text value, option id, "true"/"false", or for [FieldKind.MULTI] the option id to flip. */
    data class Field(val id: String, val value: String) : PhoneEvent
    data class Action(val id: String) : PhoneEvent
    /** CASTING `text`: fills the focused text field on the TV. */
    data class Text(val text: String) : PhoneEvent
    /** CASTING `key`: up, down, left, right, ok, back, home, options… */
    data class Key(val key: String, val longPress: Boolean = false) : PhoneEvent
}

/** Parses phone → TV WebSocket messages and writes TV → phone ones. */
object PhoneProtocol {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }

    /** Longest text accepted from a phone (a long M3U link with a token fits easily). */
    const val MAX_TEXT = 4096

    val KEYS = setOf("up", "down", "left", "right", "ok", "back", "home", "options", "play")

    /** `{type:"hello", token}` → the token; null for anything else. */
    fun helloToken(text: String): String? = runCatching {
        val o = json.parseToJsonElement(text).jsonObject
        if (o.str("type") == "hello") o.str("token") else null
    }.getOrNull()

    /** Null for unknown, malformed or oversized messages. */
    fun parse(text: String): PhoneEvent? {
        if (text.length > MAX_TEXT * 2) return null
        val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        return when (o.str("type")) {
            "field" -> {
                val id = o.str("id")?.takeIf { it.isNotEmpty() && it.length <= 64 } ?: return null
                val value = o.str("value") ?: return null
                if (value.length > MAX_TEXT) null else PhoneEvent.Field(id, value)
            }
            "action" -> o.str("id")?.takeIf { it.isNotEmpty() && it.length <= 64 }?.let { PhoneEvent.Action(it) }
            "text" -> o.str("text")?.takeIf { it.length <= MAX_TEXT }?.let { PhoneEvent.Text(it) }
            "key" -> o.str("key")?.takeIf { it in KEYS }?.let {
                PhoneEvent.Key(it, o["longPress"]?.jsonPrimitive?.booleanOrNull == true)
            }
            else -> null
        }
    }

    fun state(form: PhoneForm): String = json.encodeToString(Envelope.serializer(), Envelope("form", form))

    @Serializable
    private data class Envelope(val type: String, val form: PhoneForm)

    private fun JsonObject.str(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()
}
