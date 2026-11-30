package app.shasha.tv.platform

import android.view.KeyEvent

/** Android key codes → [RemoteKey] (table in docs/ANDROID_TV.md › Keys). D-pad moves map to null. */
object AndroidKeys {
    fun map(keyCode: Int): RemoteKey? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_BUTTON_A -> RemoteKey.Ok
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> RemoteKey.Back
        // KEYCODE_BACK stays with the system so OnBackPressedDispatcher (and predictive back) handle it.
        KeyEvent.KEYCODE_PROG_BLUE, KeyEvent.KEYCODE_BUTTON_X -> RemoteKey.Blue
        KeyEvent.KEYCODE_PROG_YELLOW, KeyEvent.KEYCODE_BUTTON_Y -> RemoteKey.Yellow
        KeyEvent.KEYCODE_PROG_RED -> RemoteKey.Red
        KeyEvent.KEYCODE_PROG_GREEN -> RemoteKey.Green
        KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_BUTTON_R2 -> RemoteKey.ChannelUp
        KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_BUTTON_L2 -> RemoteKey.ChannelDown
        KeyEvent.KEYCODE_BUTTON_L1 -> RemoteKey.TabPrev
        KeyEvent.KEYCODE_BUTTON_R1 -> RemoteKey.TabNext
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> RemoteKey.D0
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> RemoteKey.D1
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> RemoteKey.D2
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> RemoteKey.D3
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> RemoteKey.D4
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> RemoteKey.D5
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> RemoteKey.D6
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> RemoteKey.D7
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> RemoteKey.D8
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> RemoteKey.D9
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_BUTTON_SELECT -> RemoteKey.PlayPause
        KeyEvent.KEYCODE_MEDIA_PLAY -> RemoteKey.Play
        KeyEvent.KEYCODE_MEDIA_PAUSE -> RemoteKey.Pause
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> RemoteKey.FastForward
        KeyEvent.KEYCODE_MEDIA_REWIND -> RemoteKey.Rewind
        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_START -> RemoteKey.Menu
        KeyEvent.KEYCODE_INFO -> RemoteKey.Info
        KeyEvent.KEYCODE_GUIDE -> RemoteKey.Guide
        KeyEvent.KEYCODE_SEARCH -> RemoteKey.Search
        else -> null
    }
}
