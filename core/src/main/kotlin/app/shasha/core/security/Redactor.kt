package app.shasha.core.security

import okhttp3.HttpUrl
import java.net.URLEncoder

/**
 * Removes credentials from text before it is logged, shown in stream info / technical details,
 * or attached to a crash report.
 *
 * Covers:
 * - Xtream paths `/live|movie|series/{user}/{pass}/…` and `/timeshift/{user}/{pass}/…`
 * - query parameters like `username=`, `password=`, `token=`, `authKey=`
 * - `user:pass@host` userinfo
 * - any literal secret passed in [secrets] (e.g. the Xtream M3U form `http://host/{user}/{pass}/123`).
 */
object Redactor {
    const val MASK: String = "***"

    private val xtreamPath = Regex("""(?i)(/(?:live|movie|series|timeshift)/)[^/\s?#"']+/[^/\s?#"']+(?=/)""")
    private val sensitiveQuery = Regex(
        """(?i)([?&;](?:username|user|password|pass|passwd|pwd|token|auth|authkey|auth_key|api_key|apikey|key|secret|session)=)[^&#\s"']*""",
    )
    private val userInfo = Regex("""(?i)(\b[a-z][a-z0-9+.\-]*://)[^/@\s"']+@""")
    private val sensitiveHeaders = setOf("authorization", "cookie", "proxy-authorization", "x-api-key")

    fun redact(text: String): String {
        var out = xtreamPath.replace(text) { it.groupValues[1] + MASK + "/" + MASK }
        out = sensitiveQuery.replace(out) { it.groupValues[1] + MASK }
        out = userInfo.replace(out) { it.groupValues[1] + MASK + "@" }
        return out
    }

    /** [redact] plus literal replacement of each known secret (ignores very short values to avoid mangling text). */
    fun redact(text: String, secrets: Collection<String>): String {
        var out = redact(text)
        secrets.filter { it.length >= MIN_SECRET_LENGTH }
            .sortedByDescending { it.length }
            .forEach { s -> encodedVariants(s).forEach { v -> out = out.replace(v, MASK) } }
        return out
    }

    /** The secret as written raw, form-encoded, and as OkHttp encodes it in a path segment or query value. */
    private fun encodedVariants(secret: String): List<String> {
        val form = URLEncoder.encode(secret, "UTF-8")
        val url = HttpUrl.Builder().scheme("http").host("x.invalid")
            .addPathSegment(secret).addQueryParameter("q", secret).build()
        return listOf(secret, form, form.replace("+", "%20"), url.encodedPathSegments.first(), url.encodedQuery!!.removePrefix("q="))
            .distinct()
            .sortedByDescending { it.length }
    }

    fun redactHeaders(headers: Map<String, String>): Map<String, String> =
        headers.mapValues { (k, v) -> if (k.lowercase() in sensitiveHeaders) MASK else redact(v) }

    private const val MIN_SECRET_LENGTH = 3
}
