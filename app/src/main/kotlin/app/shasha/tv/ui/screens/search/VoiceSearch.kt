package app.shasha.tv.ui.screens.search

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.core.content.ContextCompat

enum class VoiceState { IDLE, LISTENING, UNAVAILABLE, DENIED, NOT_HEARD }

/**
 * In-app voice search (ANDROID_TV.md › Voice): the system speech recognizer in the app's language.
 * The microphone permission is asked the first time it is used. The remote's own mic and SEARCH keys
 * usually belong to the system assistant, so this runs from the Yellow key, Hold OK › Voice or the mic tile.
 */
@Stable
class VoiceSearch internal constructor(private val context: Context) {
    var state by mutableStateOf(VoiceState.IDLE)
        internal set
    /** What has been heard so far, shown in the search field while listening. */
    var partial by mutableStateOf("")
        internal set

    internal var language: String = "en"
    internal var onText: (String) -> Unit = {}
    internal var askPermission: () -> Unit = {}
    private var recognizer: SpeechRecognizer? = null

    fun start() {
        if (state == VoiceState.LISTENING) { stop(); return }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) { state = VoiceState.UNAVAILABLE; return }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            askPermission(); return
        }
        listen()
    }

    internal fun permissionAnswered(granted: Boolean) { if (granted) listen() else state = VoiceState.DENIED }

    private fun listen() {
        val r = recognizer ?: runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()?.also { recognizer = it }
        if (r == null) { state = VoiceState.UNAVAILABLE; return }
        r.setRecognitionListener(listener)
        partial = ""
        state = VoiceState.LISTENING
        runCatching {
            r.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1),
            )
        }.onFailure { state = VoiceState.UNAVAILABLE }
    }

    fun stop() {
        recognizer?.cancel()
        if (state == VoiceState.LISTENING) state = VoiceState.IDLE
    }

    /** Clears a message ("didn't catch that") once the user moves on. */
    fun dismiss() { if (state != VoiceState.LISTENING) state = VoiceState.IDLE }

    internal fun release() { recognizer?.destroy(); recognizer = null }

    private val listener = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            partial = ""
            if (text.isEmpty()) state = VoiceState.NOT_HEARD else { state = VoiceState.IDLE; onText(text) }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { partial = it }
        }

        override fun onError(error: Int) {
            // Only the error code: what was said is never logged.
            Log.i(TAG, "Voice search ended with code $error")
            partial = ""
            state = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceState.DENIED
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceState.NOT_HEARD
                SpeechRecognizer.ERROR_CLIENT -> VoiceState.IDLE
                else -> VoiceState.UNAVAILABLE
            }
        }

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private companion object { const val TAG = "VoiceSearch" }
}

@Composable
fun rememberVoiceSearch(onText: (String) -> Unit): VoiceSearch {
    val context = LocalContext.current
    val voice = remember { VoiceSearch(context) }
    val currentOnText by rememberUpdatedState(onText)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { voice.permissionAnswered(it) }
    voice.language = LocalLocale.current.platformLocale.toLanguageTag()
    voice.onText = { currentOnText(it) }
    voice.askPermission = { launcher.launch(Manifest.permission.RECORD_AUDIO) }
    DisposableEffect(voice) { onDispose { voice.release() } }
    return voice
}
