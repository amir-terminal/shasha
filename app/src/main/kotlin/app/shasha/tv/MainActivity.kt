package app.shasha.tv

import app.shasha.tv.playback.PlayerController
import javax.inject.Inject

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import app.shasha.tv.platform.WatchNextLink
import app.shasha.tv.platform.AndroidKeys
import app.shasha.tv.platform.KeyResult
import app.shasha.tv.platform.KeyRouter
import app.shasha.tv.platform.LocaleController
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.ui.components.RemoteActionHost
import app.shasha.tv.ui.navigation.ShashaApp
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var player: PlayerController
    @Inject lateinit var multiview: app.shasha.tv.playback.MultiviewController

    private val keyRouter = KeyRouter()
    private val actions = RemoteActionHost()
    /** A Watch Next row opened from the TV home, until the app has played it. */
    private val watchNext = mutableStateOf<WatchNextLink?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleController.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        watchNext.value = WatchNextLink.from(intent)
        demo(intent)
        setContent { ShashaApp(host = actions, onExit = ::finish, watchNext = watchNext.value, onWatchNextHandled = { watchNext.value = null }) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        WatchNextLink.from(intent)?.let { watchNext.value = it }
        demo(intent)
    }

    /** Debug builds: `--es demo_hero clash` shows a sample big-night hero on Home (DesignData). */
    private fun demo(intent: Intent) {
        if (BuildConfig.DEBUG && intent.hasExtra("demo_hero")) app.shasha.tv.ui.design.DesignData.demoHero = intent.getStringExtra("demo_hero")?.ifBlank { null }
        if (BuildConfig.DEBUG && intent.hasExtra("demo_bout")) app.shasha.tv.ui.design.DesignData.demoBout = intent.getStringExtra("demo_bout")?.ifBlank { null }
    }

    /** Free the decoder and the stream connection in the background; screens start playback again on return. */
    override fun onStop() {
        super.onStop()
        player.release()
        multiview.pause()
    }

    /**
     * Every key goes through [KeyRouter] first (docs/ANDROID_TV.md › Keys).
     * Activity.dispatchKeyEvent is public platform API; androidx only marks ComponentActivity's own
     * override as library-internal, which is what lint's RestrictedApi reports.
     */
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return super.dispatchKeyEvent(event)
        val result = keyRouter.onKey(
            AndroidKeys.map(event.keyCode),
            down = event.action == KeyEvent.ACTION_DOWN,
            repeatCount = event.repeatCount,
            downTimeMs = event.downTime,
            eventTimeMs = event.eventTime,
            systemLongPress = event.isLongPress,
        )
        return when (result) {
            KeyResult.PassThrough -> super.dispatchKeyEvent(event)
            KeyResult.Consumed -> true
            KeyResult.ReplayOk -> {
                // Compose clickables react to DPAD_CENTER; send a fresh press for any OK-like key.
                val down = KeyEvent(event.downTime, event.downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0, event.metaState, event.deviceId, event.scanCode, event.flags, event.source)
                val up = KeyEvent(event.downTime, event.eventTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0, event.metaState, event.deviceId, event.scanCode, event.flags, event.source)
                super.dispatchKeyEvent(down)
                super.dispatchKeyEvent(up)
                true
            }
            is KeyResult.Emit -> {
                if (result.action == RemoteAction.Back) onBackPressedDispatcher.onBackPressed()
                else actions.dispatch(result.action)
                true
            }
        }
    }
}
