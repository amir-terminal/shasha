package app.shasha.core.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SecretTemplateTest {
    private val secrets = listOf("fixture user", "p@ss/w0rd")

    @Test
    fun `xtream path form round-trips without the secrets`() {
        val url = "http://xtream.example.invalid:8080/live/fixture%20user/p@ss%2Fw0rd/101.ts"
        val sealed = SecretTemplate.seal(url, secrets, "fixture user", "p@ss/w0rd")
        assertEquals("http://xtream.example.invalid:8080/live/{{s0:p}}/{{s1:p}}/101.ts", sealed)
        assertEquals(url, SecretTemplate.open(sealed, secrets))
    }

    @Test
    fun `short xtream values are sealed by position`() {
        val s = listOf("ab", "cd")
        val sealed = SecretTemplate.seal("http://h.example.invalid/movie/ab/cd/5.mkv", s, "ab", "cd")
        assertFalse(sealed.contains("/ab/"))
        assertEquals("http://h.example.invalid/movie/ab/cd/5.mkv", SecretTemplate.open(sealed, s))
    }

    @Test
    fun `query values in raw and form encoding`() {
        val url = "http://h.example.invalid/get.php?username=fixture+user&password=p%40ss%2Fw0rd&type=m3u"
        val sealed = SecretTemplate.seal(url, secrets)
        assertFalse(sealed.contains("fixture"))
        assertFalse(sealed.contains("w0rd"))
        assertTrue(SecretTemplate.isSealed(sealed))
        assertEquals(url, SecretTemplate.open(sealed, secrets))
    }

    @Test
    fun `text without secrets is unchanged`() {
        val url = "https://cdn.example.invalid/stream/index.m3u8"
        assertEquals(url, SecretTemplate.seal(url, secrets))
        assertFalse(SecretTemplate.isSealed(url))
    }
}
