package app.shasha.tv.data

import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamKind
import app.shasha.core.model.XtreamCredentials
import app.shasha.tv.data.db.SourceEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StoredSourceTest {
    private val xtream = SourceConfig.Xtream("x1", "My TV", XtreamCredentials("http://tv.example.invalid:8080", "viewer01", "s3cret-pass"))

    @Test
    fun `stored streams never contain the login and open back to the same link`() {
        val url = "http://tv.example.invalid:8080/live/viewer01/s3cret-pass/101.m3u8"
        val json = StreamSealer(xtream).encode(listOf(StreamCandidate("x1", SourceKind.XTREAM, StreamKind.DIRECT, url, mapOf("Referer" to "http://tv.example.invalid/?password=s3cret-pass"))))
        assertFalse(json.contains("s3cret-pass"), json)
        assertFalse(json.contains("viewer01"), json)
        val back = StreamSealer.decode(json, "x1", SourceKind.XTREAM, xtream.secrets).single()
        assertEquals(url, back.url)
        assertEquals("http://tv.example.invalid/?password=s3cret-pass", back.headers["Referer"])
    }

    @Test
    fun `playlist links with tokens are sealed too`() {
        val m3u = SourceConfig.M3u("m1", "List", "http://pl.example.invalid/get.php?username=viewer01&password=s3cret-pass&type=m3u_plus")
        val json = StreamSealer(m3u).encode(listOf(StreamCandidate("m1", SourceKind.M3U, StreamKind.DIRECT, "http://pl.example.invalid/viewer01/s3cret-pass/7")))
        assertFalse(json.contains("s3cret-pass"))
        assertEquals("http://pl.example.invalid/viewer01/s3cret-pass/7", StreamSealer.decode(json, "m1", SourceKind.M3U, m3u.secrets).single().url)
    }

    @Test
    fun `config round-trips through row and secrets`() {
        val row = SourceEntity(id = "x1", kind = "XTREAM", name = "My TV", position = 0, addedAtMs = 0)
        val back = row.toConfig(xtream.toSecrets()) as SourceConfig.Xtream
        assertEquals(xtream.credentials, back.credentials)
        assertEquals("tv.example.invalid", xtream.displayHost())
        assertEquals(FILE_HOST, SourceConfig.M3u("f", "USB", "content://media/list.m3u").displayHost())
        assertTrue(row.toConfig(null) == null)
    }
}
