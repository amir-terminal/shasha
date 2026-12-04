package app.shasha.core

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.InputStream

object Fixtures {
    fun stream(path: String): InputStream =
        Fixtures::class.java.getResourceAsStream("/$path") ?: error("Missing fixture $path")

    fun text(path: String): String = stream(path).use { it.readBytes().toString(Charsets.UTF_8) }
}

/**
 * Offline HTTP for client tests: an interceptor answers each request from [routes]
 * (first predicate that matches the full URL wins) and records every requested URL.
 */
class FakeHttp(
    private val routes: List<Pair<(String) -> Boolean, Pair<Int, String>>>,
    /** Response headers for a URL (none by default). */
    var responseHeaders: (String) -> Map<String, String> = { emptyMap() },
) {
    val requested: MutableList<String> = mutableListOf()
    val requestHeaders: MutableList<Map<String, String>> = mutableListOf()

    val client: OkHttpClient = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        val req = chain.request()
        val url = req.url.toString()
        requested += url
        requestHeaders += req.headers.toMap()
        val (code, body) = routes.firstOrNull { it.first(url) }?.second ?: (404 to "")
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("fixture")
            .also { b -> responseHeaders(url).forEach { (k, v) -> b.header(k, v) } }
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }).build()

    companion object {
        fun route(contains: String, fixture: String, code: Int = 200): Pair<(String) -> Boolean, Pair<Int, String>> =
            Pair({ url: String -> contains in url }, code to Fixtures.text(fixture))

        fun raw(contains: String, body: String, code: Int = 200): Pair<(String) -> Boolean, Pair<Int, String>> =
            Pair({ url: String -> contains in url }, code to body)
    }
}
