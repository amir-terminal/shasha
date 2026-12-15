package app.shasha.core.client

import app.shasha.core.FakeHttp
import app.shasha.core.FakeHttp.Companion.raw
import app.shasha.core.FakeHttp.Companion.route
import app.shasha.core.Fixtures
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceTestResult
import app.shasha.core.model.XtreamCredentials
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SourceTesterTest {
    private val http = FakeHttp(
        listOf(
            route("good.example.invalid/list.m3u", "m3u/basic.m3u"),
            route("html.example.invalid", "m3u/not_a_playlist.html"),
            raw("gone.example.invalid", "", 404),
            route("guide.example.invalid", "xmltv/guide.xml"),
            route("addon.example.invalid", "stremio/manifest.json"),
            route("good-xtream.example.invalid", "xtream/account.json"),
            route("bad-xtream.example.invalid", "xtream/account_auth_failed.json"),
        ),
    )
    private val tester = SourceTester(http.client, { if (it == "content://usb/a.m3u") Fixtures.stream("m3u/basic.m3u") else null })

    private fun test(c: SourceConfig) = runBlocking { tester.test(c) }

    @Test
    fun `playlist link reports channel counts and guide links`() {
        val r = test(SourceConfig.M3u("m", "M", "http://good.example.invalid/list.m3u"))
        val ok = assertInstanceOf(SourceTestResult.Ok::class.java, r)
        assertEquals(3, ok.summary.liveChannels)
        assertEquals(1, ok.summary.movies)
        assertEquals(2, ok.summary.epgUrls.size)
    }

    @Test
    fun `an HTML page is not a playlist`() {
        assertInstanceOf(SourceTestResult.Invalid::class.java, test(SourceConfig.M3u("m", "M", "http://html.example.invalid/list.m3u")))
    }

    @Test
    fun `a missing playlist is unreachable and the link's password is hidden`() {
        val r = test(SourceConfig.M3u("m", "M", "http://gone.example.invalid/get.php?username=me&password=hunter22"))
        val u = assertInstanceOf(SourceTestResult.Unreachable::class.java, r)
        assertFalse(u.message.contains("hunter22"), u.message)
    }

    @Test
    fun `playlist file is opened locally`() {
        assertInstanceOf(SourceTestResult.Ok::class.java, test(SourceConfig.M3u("m", "M", "content://usb/a.m3u")))
        assertInstanceOf(SourceTestResult.Unreachable::class.java, test(SourceConfig.M3u("m", "M", "content://usb/missing.m3u")))
    }

    @Test
    fun `xtream login is checked against the account`() {
        val ok = test(SourceConfig.Xtream("x", "X", XtreamCredentials("good-xtream.example.invalid", "u", "pw-123")))
        assertTrue((ok as SourceTestResult.Ok).summary.account!!.authenticated)
        val bad = test(SourceConfig.Xtream("x", "X", XtreamCredentials("bad-xtream.example.invalid", "u", "pw-123")))
        val auth = assertInstanceOf(SourceTestResult.AuthFailed::class.java, bad)
        assertFalse(auth.message.contains("pw-123"))
    }

    @Test
    fun `guide and addon`() {
        val g = test(SourceConfig.Xmltv("g", "G", "http://guide.example.invalid/epg.xml"))
        assertEquals(3, (g as SourceTestResult.Ok).summary.guideChannels)
        val a = test(SourceConfig.StremioAddon("a", "A", "https://addon.example.invalid/manifest.json"))
        assertTrue((a as SourceTestResult.Ok).summary.addonName!!.isNotBlank())
        val preview = a.summary.addon!!
        assertEquals(a.summary.addonName, preview.name)
        assertTrue(preview.catalogs > 0 && "catalog" in preview.resources && "stream" in preview.resources)
    }

    @Test
    fun `source configs never print secrets`() {
        val x = SourceConfig.Xtream("x", "X", XtreamCredentials("h.example.invalid", "user1", "pw-999"))
        assertFalse(x.toString().contains("pw-999"))
        assertFalse(x.toString().contains("user1"))
        val m = SourceConfig.M3u("m", "M", "http://h.example.invalid/get.php?username=user1&password=pw-999")
        assertFalse(m.toString().contains("pw-999"))
    }
}
