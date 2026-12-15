package app.shasha.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Profile PINs (02-04): 4 digits, stored only as a salted, stretched hash (PBKDF2-HMAC-SHA256, written
 * by hand because `PBKDF2WithHmacSHA256` needs API 26). 5 wrong tries start a 60 s wait; a correct PIN
 * keeps the profile unlocked for 4 hours (the app also locks again when the TV sleeps).
 */
object PinPolicy {
    const val LENGTH = 4
    const val MAX_TRIES = 5
    const val COOLDOWN_MS = 60_000L
    const val UNLOCK_MS = 4 * 60 * 60_000L
    private const val ITERATIONS = 20_000
    private const val VERSION = "p1"

    fun isValid(pin: String) = pin.length == LENGTH && pin.all { it in '0'..'9' }

    /** `p1:<iterations>:<salt hex>:<hash hex>`. Never contains the PIN. */
    fun hash(pin: String, random: SecureRandom = SecureRandom()): String {
        require(isValid(pin)) { "PIN must be $LENGTH digits" }
        val salt = ByteArray(16).also(random::nextBytes)
        return listOf(VERSION, ITERATIONS.toString(), salt.hex(), pbkdf2(pin, salt, ITERATIONS).hex()).joinToString(":")
    }

    fun matches(pin: String, stored: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != 4 || parts[0] != VERSION) return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it in 1..1_000_000 } ?: return false
        val salt = parts[2].unhex() ?: return false
        val expected = parts[3].unhex() ?: return false
        return MessageDigest.isEqual(pbkdf2(pin, salt, iterations), expected)
    }

    /** What happened to one attempt, and the state to keep (persist it so a restart doesn't skip the wait). */
    fun attempt(state: PinGuard, correct: Boolean, nowMs: Long): Pair<PinOutcome, PinGuard> {
        state.coolingUntil(nowMs)?.let { return PinOutcome.CoolingDown(it) to state }
        if (correct) return PinOutcome.Unlocked(nowMs + UNLOCK_MS) to PinGuard()
        val failures = state.failures + 1
        return if (failures >= MAX_TRIES) {
            val until = nowMs + COOLDOWN_MS
            PinOutcome.CoolingDown(until) to PinGuard(failures = 0, cooldownUntilMs = until)
        } else {
            PinOutcome.Wrong(MAX_TRIES - failures) to PinGuard(failures = failures)
        }
    }

    private fun pbkdf2(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(pin.toByteArray(Charsets.UTF_8), "HmacSHA256")) }
        // One 32-byte block (block index 1) is all we need.
        var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val out = u.copyOf()
        repeat(iterations - 1) {
            u = mac.doFinal(u)
            for (i in out.indices) out[i] = (out[i].toInt() xor u[i].toInt()).toByte()
        }
        return out
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    private fun String.unhex(): ByteArray? =
        if (length % 2 != 0 || any { it !in '0'..'9' && it !in 'a'..'f' }) null
        else ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

/** Wrong tries so far and the end of a running wait. */
data class PinGuard(val failures: Int = 0, val cooldownUntilMs: Long = 0) {
    fun coolingUntil(nowMs: Long): Long? = cooldownUntilMs.takeIf { it > nowMs }
}

sealed interface PinOutcome {
    data class Unlocked(val untilMs: Long) : PinOutcome
    data class Wrong(val triesLeft: Int) : PinOutcome
    data class CoolingDown(val untilMs: Long) : PinOutcome
}
