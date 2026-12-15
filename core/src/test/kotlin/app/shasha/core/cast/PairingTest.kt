package app.shasha.core.cast

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PairingTest {
    private var clock = 1_000L
    private val pairing = Pairing(now = { clock })

    @Test
    fun `offer has a 4-digit code and a long secret`() {
        val o = pairing.current()
        assertTrue(o.code.matches(Regex("\\d{4}")))
        assertEquals(12, o.secret.length)
    }

    @Test
    fun `the QR secret pairs and the token is only kept hashed`() {
        val o = pairing.current()
        val r = pairing.pair(o.secret, null)
        assertInstanceOf(Pairing.Result.Paired::class.java, r)
        r as Pairing.Result.Paired
        assertEquals(Pairing.hashToken(r.token), r.tokenHash)
        assertNotEquals(r.token, r.tokenHash)
        assertEquals(64, r.tokenHash.length)
        assertTrue(Pairing.verify(r.token, listOf("x", r.tokenHash)))
        assertFalse(Pairing.verify(r.token + "x", listOf(r.tokenHash)))
        assertFalse(Pairing.verify(null, listOf(r.tokenHash)))
    }

    @Test
    fun `the typed code pairs`() {
        val o = pairing.current()
        assertInstanceOf(Pairing.Result.Paired::class.java, pairing.pair(null, " ${o.code} "))
    }

    @Test
    fun `the code is only revealed to a phone with the secret`() {
        val o = pairing.current()
        assertEquals(o.code, pairing.codeFor(o.secret))
        assertNull(pairing.codeFor("nope"))
        assertNull(pairing.codeFor(null))
    }

    @Test
    fun `five wrong codes replace the offer`() {
        val first = pairing.current()
        val wrong = if (first.code == "0000") "1111" else "0000"
        var changed: Pairing.Offer? = null
        pairing.onChange { changed = it }
        repeat(4) { assertEquals(Pairing.Result.WrongCode, pairing.pair(null, wrong)) }
        assertEquals(Pairing.Result.NewCode, pairing.pair(null, wrong))
        assertNotEquals(first.secret, pairing.current().secret)
        assertEquals(pairing.current(), changed)
        // The old secret no longer works.
        assertEquals(Pairing.Result.WrongCode, pairing.pair(first.secret, null))
    }

    @Test
    fun `wrong secrets don't use up code attempts`() {
        val o = pairing.current()
        repeat(20) { pairing.pair("guess$it", null) }
        assertEquals(o, pairing.current())
    }

    @Test
    fun `offers expire`() {
        val o = pairing.current()
        clock += 16 * 60_000L
        assertNotEquals(o.secret, pairing.current().secret)
    }

    @Test
    fun `pair url brackets ipv6`() {
        assertEquals("http://192.168.1.5:8571/pair?code=abc", Pairing.pairUrl("192.168.1.5", 8571, "abc"))
        assertEquals("http://[fe80::1]:8571/pair?code=abc", Pairing.pairUrl("fe80::1", 8571, "abc"))
    }
}
