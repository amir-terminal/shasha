package app.shasha.tv.platform

/** Remote keys the app cares about, after mapping Android key codes (see [AndroidKeys]). */
enum class RemoteKey {
    Ok, Back, Blue, Yellow, Red, Green,
    ChannelUp, ChannelDown, TabPrev, TabNext,
    D0, D1, D2, D3, D4, D5, D6, D7, D8, D9,
    PlayPause, Play, Pause, FastForward, Rewind,
    Menu, Info, Guide, Search,
}

enum class ColorKey { Blue, Yellow, Red, Green }

enum class MediaKey { PlayPause, Play, Pause, FastForward, Rewind }

/** Semantic actions delivered to screens. D-pad moves are left to Compose focus. */
sealed interface RemoteAction {
    /** Hold OK, or the MENU key: options for the focused item. */
    data object Options : RemoteAction
    data object Back : RemoteAction
    data class Color(val key: ColorKey) : RemoteAction
    /** CH ±: +1 = up/next page, -1 = down/previous page. */
    data class Channel(val delta: Int) : RemoteAction
    /** Previous/next tab (L1/R1). */
    data class Tab(val delta: Int) : RemoteAction
    data class Digit(val value: Int) : RemoteAction
    data class Media(val key: MediaKey) : RemoteAction
    data object Info : RemoteAction
    data object Guide : RemoteAction
    data object Search : RemoteAction
}

/** What the host should do with a key event. */
sealed interface KeyResult {
    /** Let the view hierarchy (Compose focus, clickables) handle it. */
    data object PassThrough : KeyResult
    /** Swallow the event. */
    data object Consumed : KeyResult
    /** Swallow the event and deliver [action]. */
    data class Emit(val action: RemoteAction) : KeyResult
    /** A short OK press finished: swallow the real event and replay a click (down + up) to the focused item. */
    data object ReplayOk : KeyResult
}

/**
 * Turns key events into [RemoteAction]s. Pure logic, no Android types, so it is unit-tested on the JVM.
 *
 * OK is held back until release so a long press (≥ [longPressMs], or the system's FLAG_LONG_PRESS)
 * can open the options menu without also clicking the focused item. Long press fires on the first
 * repeat past the threshold, or on release for remotes that send no repeats.
 */
class KeyRouter(private val longPressMs: Long = LONG_PRESS_MS) {

    private var okDownAt = -1L
    private var okLongFired = false

    /** [key] null = a key this router doesn't handle (D-pad and everything unknown). */
    /** [systemLongPress]: the event carries Android's FLAG_LONG_PRESS (the system's own long-press timeout passed). */
    fun onKey(
        key: RemoteKey?,
        down: Boolean,
        repeatCount: Int,
        downTimeMs: Long,
        eventTimeMs: Long,
        systemLongPress: Boolean = false,
    ): KeyResult {
        if (key == null) return KeyResult.PassThrough
        if (key == RemoteKey.Ok) return onOk(down, repeatCount, downTimeMs, eventTimeMs, systemLongPress)
        // Back goes to the OnBackPressedDispatcher so BackHandlers stay the single source of truth.
        if (key == RemoteKey.Back) return if (down) KeyResult.Consumed else KeyResult.Emit(RemoteAction.Back)

        val action = actionFor(key)
        return when {
            // Repeating keys (CH ±, seek) act on every down; the rest act once per press.
            down && (repeatCount == 0 || key in REPEATABLE) -> KeyResult.Emit(action)
            else -> KeyResult.Consumed
        }
    }

    private fun onOk(down: Boolean, repeatCount: Int, downTimeMs: Long, eventTimeMs: Long, systemLongPress: Boolean): KeyResult {
        if (down) {
            if (repeatCount == 0) {
                okDownAt = downTimeMs
                okLongFired = false
                return KeyResult.Consumed
            }
            if (okDownAt < 0) okDownAt = downTimeMs // first event we saw was a repeat
            if (!okLongFired && (systemLongPress || eventTimeMs - okDownAt >= longPressMs)) {
                okLongFired = true
                return KeyResult.Emit(RemoteAction.Options)
            }
            return KeyResult.Consumed
        }
        // Up.
        val start = if (okDownAt >= 0) okDownAt else downTimeMs
        val fired = okLongFired
        okDownAt = -1L
        okLongFired = false
        return when {
            fired -> KeyResult.Consumed
            eventTimeMs - start >= longPressMs -> KeyResult.Emit(RemoteAction.Options)
            else -> KeyResult.ReplayOk
        }
    }

    companion object {
        const val LONG_PRESS_MS = 500L

        private val REPEATABLE = setOf(
            RemoteKey.ChannelUp, RemoteKey.ChannelDown, RemoteKey.FastForward, RemoteKey.Rewind,
        )

        fun actionFor(key: RemoteKey): RemoteAction = when (key) {
            RemoteKey.Ok, RemoteKey.Menu -> RemoteAction.Options
            RemoteKey.Back -> RemoteAction.Back
            RemoteKey.Blue -> RemoteAction.Color(ColorKey.Blue)
            RemoteKey.Yellow -> RemoteAction.Color(ColorKey.Yellow)
            RemoteKey.Red -> RemoteAction.Color(ColorKey.Red)
            RemoteKey.Green -> RemoteAction.Color(ColorKey.Green)
            RemoteKey.ChannelUp -> RemoteAction.Channel(+1)
            RemoteKey.ChannelDown -> RemoteAction.Channel(-1)
            RemoteKey.TabPrev -> RemoteAction.Tab(-1)
            RemoteKey.TabNext -> RemoteAction.Tab(+1)
            RemoteKey.D0 -> RemoteAction.Digit(0)
            RemoteKey.D1 -> RemoteAction.Digit(1)
            RemoteKey.D2 -> RemoteAction.Digit(2)
            RemoteKey.D3 -> RemoteAction.Digit(3)
            RemoteKey.D4 -> RemoteAction.Digit(4)
            RemoteKey.D5 -> RemoteAction.Digit(5)
            RemoteKey.D6 -> RemoteAction.Digit(6)
            RemoteKey.D7 -> RemoteAction.Digit(7)
            RemoteKey.D8 -> RemoteAction.Digit(8)
            RemoteKey.D9 -> RemoteAction.Digit(9)
            RemoteKey.PlayPause -> RemoteAction.Media(MediaKey.PlayPause)
            RemoteKey.Play -> RemoteAction.Media(MediaKey.Play)
            RemoteKey.Pause -> RemoteAction.Media(MediaKey.Pause)
            RemoteKey.FastForward -> RemoteAction.Media(MediaKey.FastForward)
            RemoteKey.Rewind -> RemoteAction.Media(MediaKey.Rewind)
            RemoteKey.Info -> RemoteAction.Info
            RemoteKey.Guide -> RemoteAction.Guide
            RemoteKey.Search -> RemoteAction.Search
        }
    }
}
