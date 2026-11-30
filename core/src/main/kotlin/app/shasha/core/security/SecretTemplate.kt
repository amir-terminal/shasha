package app.shasha.core.security

import okhttp3.HttpUrl
import java.net.URLEncoder

/**
 * Keeps credentials out of the database. Before a stream link is stored, every secret in it
 * (Xtream username and password, playlist tokens) is replaced by a placeholder such as `{{s1:p}}`.
 * At play time the link is opened again with the secrets from the encrypted SecretStore.
 *
 * Placeholders record how the secret was encoded (raw, form-encoded or as a URL path segment) so
 * [open] restores the exact original text.
 */
object SecretTemplate {
    private const val MIN_LITERAL = 3
    // Closing braces escaped too: Android's ICU regex engine rejects a bare "}".
    private val placeholder = Regex("""\{\{s(\d+):([rfp])\}\}""")
    private val xtreamPath = Regex("""(?i)(/(?:live|movie|series|timeshift)/)([^/?#]+)/([^/?#]+)/""")

    /**
     * Replaces [secrets] in [text] with placeholders. With [xtreamUser]/[xtreamPassword] set, the
     * `/live/{user}/{pass}/` path form is replaced by position too, so very short values are covered.
     */
    fun seal(text: String, secrets: List<String>, xtreamUser: String? = null, xtreamPassword: String? = null): String {
        var out = text
        if (xtreamUser != null && xtreamPassword != null) {
            val u = secrets.indexOf(xtreamUser)
            val p = secrets.indexOf(xtreamPassword)
            if (u >= 0 && p >= 0) {
                out = xtreamPath.replace(out) { m ->
                    val user = m.groupValues[2]
                    val pass = m.groupValues[3]
                    if (user == variant(xtreamUser, 'p') && pass == variant(xtreamPassword, 'p')) {
                        m.groupValues[1] + "{{s$u:p}}/{{s$p:p}}/"
                    } else {
                        m.value
                    }
                }
            }
        }
        val literal = secrets.withIndex().filter { it.value.length >= MIN_LITERAL }
            .flatMap { (i, s) -> listOf('r', 'f', 'p').map { Triple(i, it, variant(s, it)) } }
            .distinctBy { it.third }
            .sortedByDescending { it.third.length }
        for ((i, kind, value) in literal) out = out.replace(value, "{{s$i:$kind}}")
        return out
    }

    /** Restores the placeholders written by [seal]. Unknown indexes are left as they are. */
    fun open(text: String, secrets: List<String>): String =
        placeholder.replace(text) { m ->
            val i = m.groupValues[1].toInt()
            secrets.getOrNull(i)?.let { variant(it, m.groupValues[2][0]) } ?: m.value
        }

    fun isSealed(text: String): Boolean = placeholder.containsMatchIn(text)

    private fun variant(secret: String, kind: Char): String = when (kind) {
        'f' -> URLEncoder.encode(secret, "UTF-8")
        'p' -> HttpUrl.Builder().scheme("http").host("x.invalid").addPathSegment(secret).build().encodedPathSegments.first()
        else -> secret
    }
}
