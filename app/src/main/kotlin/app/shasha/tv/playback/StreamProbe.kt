package app.shasha.tv.playback

import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Quick check that another stream answers (06-03 "Working · responds in 0.4 s"): HLS must return a
 * playlist, anything else its first bytes. The connection is closed right away.
 */
object StreamProbe {
    private const val TIMEOUT_S = 5L

    /** Milliseconds until the stream answered, or null when it didn't. Never throws, never logs the link. */
    suspend fun check(http: OkHttpClient, candidate: StreamCandidate): Long? = withContext(Dispatchers.IO) {
        val url = candidate.url ?: return@withContext null
        runCatching {
            val client = http.newBuilder().callTimeout(TIMEOUT_S, TimeUnit.SECONDS).build()
            val req = Request.Builder().url(url).apply { candidate.headers.forEach { (k, v) -> header(k, v) } }.build()
            val start = System.nanoTime()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@runCatching null
                val head = r.body.source().let { src -> src.request(188); src.buffer.snapshot(minOf(src.buffer.size, 188L).toInt()) }
                val ok = when (candidate.format) {
                    StreamFormat.HLS -> head.utf8().trimStart('\uFEFF', ' ', '\r', '\n').startsWith("#EXTM3U")
                    else -> head.size > 0
                }
                if (ok) (System.nanoTime() - start) / 1_000_000 else null
            }
        }.getOrNull()
    }
}
