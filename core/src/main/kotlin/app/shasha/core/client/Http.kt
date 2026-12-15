package app.shasha.core.client

import app.shasha.core.security.Redactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Failures from sources. Messages are always redacted: they may reach logs, crash reports
 * and the "Technical details" panel.
 */
sealed class SourceException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    /** Wrong username/password, expired or banned account. */
    class AuthFailed(message: String) : SourceException(message)
    /** [body]: the start of the error response (the sports proxy explains itself there); never put in the message. */
    class Http(val code: Int, message: String, val body: String = "") : SourceException(message)
    class Network(message: String, cause: Throwable?) : SourceException(message, cause)
    class Malformed(message: String, cause: Throwable? = null) : SourceException(message, cause)
}

/** Awaits an OkHttp call without blocking a thread; cancelling the coroutine cancels the call. */
internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            cont.resume(response) { _, r, _ -> r.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            cont.resumeWithException(e)
        }
    })
}

/**
 * GETs [url] and hands the successful response to [read]. Errors become [SourceException]s
 * whose messages are scrubbed of the URL credentials and of [secrets].
 */
internal suspend fun <T> OkHttpClient.getAndRead(
    url: String,
    headers: Map<String, String> = emptyMap(),
    secrets: Collection<String> = emptyList(),
    read: (Response) -> T,
): T {
    val request = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.get().build()
    val safeUrl = Redactor.redact(url, secrets)
    val response = try {
        newCall(request).await()
    } catch (e: IOException) {
        throw SourceException.Network("Request failed for $safeUrl: ${Redactor.redact(e.message ?: e.javaClass.simpleName, secrets)}", null)
    }
    response.use {
        when (it.code) {
            in 200..299 -> Unit
            401, 403 -> throw SourceException.AuthFailed("HTTP ${it.code} for $safeUrl")
            else -> {
                val body = runCatching { withContext(Dispatchers.IO) { Redactor.redact(it.peekBody(4_096).string(), secrets) } }.getOrDefault("")
                throw SourceException.Http(it.code, "HTTP ${it.code} for $safeUrl", body)
            }
        }
        // Reading the body blocks; never do it on the caller's (possibly main) thread.
        return try {
            withContext(Dispatchers.IO) { read(it) }
        } catch (e: SourceException) {
            throw e
        } catch (e: Exception) {
            throw SourceException.Malformed("Unreadable response from $safeUrl: ${e.javaClass.simpleName}", null)
        }
    }
}
