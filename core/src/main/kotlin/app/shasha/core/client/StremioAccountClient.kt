package app.shasha.core.client

import app.shasha.core.parser.arr
import app.shasha.core.parser.obj
import app.shasha.core.parser.objects
import app.shasha.core.parser.str
import app.shasha.core.security.Redactor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** A signed-in Stremio account. [authKey] is a secret: stored encrypted, never logged. */
class StremioSession(val authKey: String, val email: String?) {
    override fun toString(): String = "StremioSession(email=${email?.let { "***" }}, authKey=***)"
}

/** An addon from the account's collection. */
data class StremioAccountAddon(val manifestUrl: String, val name: String?)

/**
 * Stremio account (**VERIFY** — unofficial API at api.strem.io). Behind an interface and a feature
 * flag so the app keeps working with manually added addons if it changes.
 */
interface IStremioAccountClient {
    suspend fun login(email: String, password: String): StremioSession
    suspend fun addonCollection(session: StremioSession): List<StremioAccountAddon>
}

class StremioAccountClient(
    private val http: OkHttpClient,
    private val apiBase: String = "https://api.strem.io/api/",
) : IStremioAccountClient {

    override suspend fun login(email: String, password: String): StremioSession {
        val body = buildJsonObject {
            put("type", "Login"); put("email", email); put("password", password); put("facebook", false)
        }
        val result = call("login", body, listOf(email, password))
        val key = result.str("authKey") ?: throw SourceException.AuthFailed("Stremio did not accept this email or password")
        return StremioSession(key, email)
    }

    override suspend fun addonCollection(session: StremioSession): List<StremioAccountAddon> {
        val body = buildJsonObject { put("type", "AddonCollectionGet"); put("authKey", session.authKey); put("update", true) }
        val result = call("addonCollectionGet", body, listOf(session.authKey))
        return result.arr("addons")?.objects().orEmpty().mapNotNull { a ->
            val url = a.str("transportUrl") ?: return@mapNotNull null
            StremioAccountAddon(url, a.obj("manifest")?.str("name"))
        }
    }

    /** POSTs to the API; errors are reported in `error` with HTTP 200. Messages never include [secrets]. */
    private suspend fun call(method: String, body: JsonObject, secrets: List<String>): JsonObject {
        val request = Request.Builder()
            .url(apiBase + method)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val response = try {
            http.newCall(request).await()
        } catch (e: IOException) {
            throw SourceException.Network("Stremio can't be reached", null)
        }
        // Reading the body is network I/O: never on the caller's thread, which is the main thread from a screen
        // (Android refuses it there, and that showed as "Unreadable answer").
        val root = withContext(Dispatchers.IO) {
            response.use {
                if (it.code !in 200..299) throw SourceException.Http(it.code, "Stremio answered HTTP ${it.code}")
                val text = try { it.body.string() } catch (e: IOException) { throw SourceException.Network("Stremio can't be reached", null) }
                runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull()
                    ?: throw SourceException.Malformed("Unreadable answer from Stremio")
            }
        }
        root.obj("error")?.let { err ->
            val msg = err.str("message") ?: "Stremio refused the request"
            val clean = Redactor.redact(msg, secrets)
            throw if (method == "login" || err.str("code") == "1") SourceException.AuthFailed(clean) else SourceException.Http(400, clean)
        }
        return root.obj("result") ?: throw SourceException.Malformed("Unreadable answer from Stremio")
    }
}
