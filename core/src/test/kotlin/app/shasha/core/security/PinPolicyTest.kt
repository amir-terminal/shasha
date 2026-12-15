package app.shasha.core.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PinPolicyTest {
    @Test
    fun `hash verifies the right PIN only and never contains it`() {
        val stored = PinPolicy.hash("4821")
        assertTrue(PinPolicy.matches("4821", stored))
        assertFalse(PinPolicy.matches("4822", stored))
        assertFalse("4821" in stored)
        assertTrue(stored.startsWith("p1:"))
    }

    @Test
    fun `same PIN gets a different salt each time`() {
        assertTrue(PinPolicy.hash("0000") != PinPolicy.hash("0000"))
    }

    @Test
    fun `malformed stored values never match`() {
        listOf("", "p1:x", "p2:1:00:00", "p1:abc:00:00", "p1:10:zz:00").forEach { assertFalse(PinPolicy.matches("1234", it), it) }
    }

    @Test
    fun `only four digits are valid`() {
        assertTrue(PinPolicy.isValid("0912"))
        listOf("123", "12345", "12a4", "").forEach { assertFalse(PinPolicy.isValid(it), it) }
    }

    @Test
    fun `five wrong tries start a 60 second wait`() {
        var guard = PinGuard()
        var now = 1_000L
        repeat(4) { i ->
            val (outcome, next) = PinPolicy.attempt(guard, correct = false, nowMs = now)
            assertEquals(PinOutcome.Wrong(4 - i), outcome)
            guard = next
        }
        val (fifth, cooling) = PinPolicy.attempt(guard, correct = false, nowMs = now)
        assertEquals(PinOutcome.CoolingDown(now + 60_000), fifth)
        // Even the right PIN waits.
        now += 59_000
        assertEquals(PinOutcome.CoolingDown(1_000L + 60_000), PinPolicy.attempt(cooling, correct = true, nowMs = now).first)
        now += 1_000
        val (after, cleared) = PinPolicy.attempt(cooling, correct = true, nowMs = now)
        assertEquals(PinOutcome.Unlocked(now + PinPolicy.UNLOCK_MS), after)
        assertEquals(PinGuard(), cleared)
    }

    @Test
    fun `a correct PIN resets the wrong tries`() {
        val (_, guard) = PinPolicy.attempt(PinGuard(failures = 3), correct = true, nowMs = 0)
        assertEquals(0, guard.failures)
    }
}
