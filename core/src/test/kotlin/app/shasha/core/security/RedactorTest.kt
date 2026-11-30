package app.shasha.core.security

import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamKind
import app.shasha.core.model.XtreamCredentials
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class RedactorTest {

    @ParameterizedTest
    @CsvSource(
        "http://h.invalid:8080/live/alice/s3cret/101.m3u8, http://h.invalid:8080/live/***/***/101.m3u8",
        "http://h.invalid/movie/alice/s3cret/555.mkv, http://h.invalid/movie/***/***/555.mkv",
        "http://h.invalid/series/alice/s3cret/9001.mp4, http://h.invalid/series/***/***/9001.mp4",
        "http://h.invalid/timeshift/alice/s3cret/60/2026-11-25:02-00/101.ts, http://h.invalid/timeshift/***/***/60/2026-11-25:02-00/101.ts",
        "http://h.invalid/player_api.php?username=alice&password=s3cret&action=get_live_streams, http://h.invalid/player_api.php?username=***&password=***&action=get_live_streams",
        "http://h.invalid/get.php?username=alice&password=s3cret&type=m3u_plus, http://h.invalid/get.php?username=***&password=***&type=m3u_plus",
        "http://h.invalid/xmltv.php?username=alice&password=s3cret, http://h.invalid/xmltv.php?username=***&password=***",
        "https://alice:s3cret@h.invalid/list.m3u, https://***@h.invalid/list.m3u",
        "https://addon.invalid/manifest.json?token=abc123, https://addon.invalid/manifest.json?token=***",
        "http://h.invalid/live/101.m3u8, http://h.invalid/live/101.m3u8",
    )
    fun `redacts credentials in every Xtream URL shape`(input: String, expected: String) {
        assertEquals(expected, Redactor.redact(input))
    }

    @Test
    fun `redacts URLs inside longer text`() {
        val text = "Source error: http://h.invalid/live/alice/s3cret/101.ts timed out; retry http://h.invalid/live/alice/s3cret/102.ts"
        val out = Redactor.redact(text)
        assertFalse("alice" in out || "s3cret" in out, out)
    }

    @Test
    fun `literal secrets cover the Xtream M3U form without a live prefix`() {
        val out = Redactor.redact("http://h.invalid:8080/alice/s3cret/101", listOf("alice", "s3cret"))
        assertEquals("http://h.invalid:8080/***/***/101", out)
    }

    @Test
    fun `url-encoded secrets are redacted too`() {
        val out = Redactor.redact("failed: http://h.invalid/x?u=a%40b", listOf("a@b"))
        assertFalse("a%40b" in out, out)
        // OkHttp keeps '@' but encodes '/' in a path segment.
        val path = Redactor.redact("http://h.invalid:8080/me/p@ss%2Fw0rd/101", listOf("p@ss/w0rd"))
        assertEquals("http://h.invalid:8080/me/***/101", path)
    }

    @Test
    fun `sensitive headers are masked`() {
        val out = Redactor.redactHeaders(mapOf("Authorization" to "Bearer x", "Cookie" to "a=b", "User-Agent" to "UA"))
        assertEquals(mapOf("Authorization" to "***", "Cookie" to "***", "User-Agent" to "UA"), out)
    }

    @Test
    fun `toString of credentials and streams never prints secrets`() {
        val creds = XtreamCredentials("h.invalid:8080", "alice", "s3cret")
        assertFalse("alice" in creds.toString() || "s3cret" in creds.toString(), creds.toString())

        val stream = StreamCandidate(
            sourceId = "x", sourceKind = SourceKind.XTREAM, kind = StreamKind.DIRECT,
            url = "http://h.invalid/live/alice/s3cret/101.m3u8", headers = mapOf("Cookie" to "session=s3cret"),
        )
        assertFalse("alice" in stream.toString() || "s3cret" in stream.toString(), stream.toString())
    }

    @Test
    fun `server normalization strips pasted API paths`() {
        assertEquals("http://h.invalid:8080", XtreamCredentials.normalizeServer(" h.invalid:8080/ "))
        assertEquals("https://h.invalid", XtreamCredentials.normalizeServer("https://h.invalid/player_api.php?username=a&password=b"))
        assertEquals("http://h.invalid/panel", XtreamCredentials.normalizeServer("http://h.invalid/panel/get.php"))
    }
}
