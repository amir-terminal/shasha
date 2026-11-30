package app.shasha.tv.platform

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KeyRouterTest {
    private val router = KeyRouter()

    private fun down(key: RemoteKey?, t: Long, repeat: Int = 0, downAt: Long = 0) = router.onKey(key, true, repeat, downAt, t)
    private fun up(key: RemoteKey?, t: Long, downAt: Long = 0) = router.onKey(key, false, 0, downAt, t)

    @Test
    fun `short OK press replays a click on release`() {
        assertEquals(KeyResult.Consumed, down(RemoteKey.Ok, 0))
        assertEquals(KeyResult.ReplayOk, up(RemoteKey.Ok, 120))
    }

    @Test
    fun `holding OK opens options once and swallows the release`() {
        down(RemoteKey.Ok, 0)
        assertEquals(KeyResult.Consumed, down(RemoteKey.Ok, 400, repeat = 1))
        assertEquals(KeyResult.Emit(RemoteAction.Options), down(RemoteKey.Ok, 520, repeat = 2))
        assertEquals(KeyResult.Consumed, down(RemoteKey.Ok, 570, repeat = 3))
        assertEquals(KeyResult.Consumed, up(RemoteKey.Ok, 900))
        // The next press starts fresh.
        down(RemoteKey.Ok, 2000, downAt = 2000)
        assertEquals(KeyResult.ReplayOk, up(RemoteKey.Ok, 2100, downAt = 2000))
    }

    @Test
    fun `system long-press flag opens options before the threshold`() {
        down(RemoteKey.Ok, 0)
        assertEquals(KeyResult.Emit(RemoteAction.Options), router.onKey(RemoteKey.Ok, true, 1, 0, 400, systemLongPress = true))
        assertEquals(KeyResult.Consumed, up(RemoteKey.Ok, 420))
    }

    @Test
    fun `long press without repeats fires on release`() {
        down(RemoteKey.Ok, 0)
        assertEquals(KeyResult.Emit(RemoteAction.Options), up(RemoteKey.Ok, 650))
    }

    @Test
    fun `dpad and unknown keys pass through`() {
        assertEquals(KeyResult.PassThrough, down(null, 0))
        assertEquals(KeyResult.PassThrough, up(null, 10))
    }

    @Test
    fun `back is delivered on release`() {
        assertEquals(KeyResult.Consumed, down(RemoteKey.Back, 0))
        assertEquals(KeyResult.Emit(RemoteAction.Back), up(RemoteKey.Back, 50))
    }

    @Test
    fun `colour keys and digits act once per press`() {
        assertEquals(KeyResult.Emit(RemoteAction.Color(ColorKey.Blue)), down(RemoteKey.Blue, 0))
        assertEquals(KeyResult.Consumed, down(RemoteKey.Blue, 600, repeat = 1))
        assertEquals(KeyResult.Consumed, up(RemoteKey.Blue, 700))
        assertEquals(KeyResult.Emit(RemoteAction.Digit(7)), down(RemoteKey.D7, 0))
    }

    @Test
    fun `channel keys repeat while held`() {
        assertEquals(KeyResult.Emit(RemoteAction.Channel(+1)), down(RemoteKey.ChannelUp, 0))
        assertEquals(KeyResult.Emit(RemoteAction.Channel(+1)), down(RemoteKey.ChannelUp, 500, repeat = 1))
        assertEquals(KeyResult.Emit(RemoteAction.Channel(-1)), down(RemoteKey.ChannelDown, 0))
    }

    @Test
    fun `every remote key has an action`() {
        assertEquals(RemoteAction.Tab(-1), KeyRouter.actionFor(RemoteKey.TabPrev))
        assertEquals(RemoteAction.Options, KeyRouter.actionFor(RemoteKey.Menu))
        RemoteKey.entries.forEach { KeyRouter.actionFor(it) }
    }
}
