package app.shasha.core.cast

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Shasha Connect pairing (docs/CASTING.md §1). The TV shows a QR code with a one-time [Offer.secret] in the link
 * and a 4-digit [Offer.code]. A phone that scanned the QR presents the secret; one that typed the address types
 * the code. Either way it gets a device token, of which only the SHA-256 hash is kept.
 *
 * Wrong codes are limited: after [maxWrongCodes] the offer is replaced, so the 4 digits can't be guessed.
 * Offers also expire after [offerTtlMs]. Thread-safe.
 */
class Pairing(
    private val now: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
    private val maxWrongCodes: Int = 5,
    private val offerTtlMs: Long = 15 * 60_000L,
) {
    data class Offer(val code: String, val secret: String, val createdAtMs: Long)

    sealed interface Result {
        /** [token] goes to the phone once; store only [tokenHash]. */
        data class Paired(val token: String, val tokenHash: String) : Result
        data object WrongCode : Result
        /** Too many wrong codes: a new offer is on the TV. */
        data object NewCode : Result
    }

    private var offer: Offer = newOffer()
    private var wrong = 0
    private val listeners = mutableListOf<(Offer) -> Unit>()

    @Synchronized
    fun current(): Offer {
        if (now() - offer.createdAtMs > offerTtlMs) replace()
        return offer
    }

    /** Called with every new offer (expiry, too many wrong codes, [renew]). */
    @Synchronized
    fun onChange(listener: (Offer) -> Unit) { listeners += listener }

    @Synchronized
    fun renew() = replace()

    /** True if [secret] is the current QR secret (lets the phone show the code it should see on the TV). */
    @Synchronized
    fun knowsSecret(secret: String?): Boolean = secret != null && constantTimeEquals(secret, current().secret)

    /** The code of the current offer, for a phone that proved it scanned the QR. */
    @Synchronized
    fun codeFor(secret: String?): String? = if (knowsSecret(secret)) offer.code else null

    /**
     * Pairs a phone that sent the QR [secret] or the typed [code]. The offer stays valid after a success so
     * several phones can pair from the same screen; it changes after too many wrong codes.
     */
    @Synchronized
    fun pair(secret: String?, code: String?): Result {
        val o = current()
        val ok = (secret != null && constantTimeEquals(secret, o.secret)) || (code != null && constantTimeEquals(code.trim(), o.code))
        if (!ok) {
            if (code == null) return Result.WrongCode
            wrong++
            if (wrong >= maxWrongCodes) { replace(); return Result.NewCode }
            return Result.WrongCode
        }
        wrong = 0
        val token = randomString(TOKEN_ALPHABET, 32)
        return Result.Paired(token, hashToken(token))
    }

    private fun replace() {
        offer = newOffer()
        wrong = 0
        listeners.forEach { it(offer) }
    }

    private fun newOffer() = Offer(
        code = (0 until 4).map { DIGITS[random.nextInt(DIGITS.length)] }.joinToString(""),
        secret = randomString(TOKEN_ALPHABET, 12),
        createdAtMs = now(),
    )

    private fun randomString(alphabet: String, length: Int) = buildString { repeat(length) { append(alphabet[random.nextInt(alphabet.length)]) } }

    companion object {
        private const val DIGITS = "0123456789"
        // No 0/O, 1/I/L: readable if someone has to copy it by hand.
        private val TOKEN_ALPHABET = (('2'..'9') + ('A'..'Z') + ('a'..'z')).filter { it !in "ILOilo" }.joinToString("")

        fun hashToken(token: String): String =
            MessageDigest.getInstance("SHA-256").digest(token.encodeToByteArray()).joinToString("") { "%02x".format(it) }

        /** True if [token] hashes to one of [hashes]. */
        fun verify(token: String?, hashes: Collection<String>): Boolean {
            if (token.isNullOrEmpty() || token.length > 128) return false
            val h = hashToken(token)
            return hashes.any { constantTimeEquals(it, h) }
        }

        fun constantTimeEquals(a: String, b: String): Boolean =
            MessageDigest.isEqual(a.encodeToByteArray(), b.encodeToByteArray())

        /** The link in the QR code. */
        fun pairUrl(host: String, port: Int, secret: String): String {
            val h = if (':' in host && !host.startsWith("[")) "[$host]" else host
            return "http://$h:$port/pair?code=$secret"
        }
    }
}
