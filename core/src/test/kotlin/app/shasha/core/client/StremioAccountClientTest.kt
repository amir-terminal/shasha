package app.shasha.core.client

import app.shasha.core.FakeHttp
import app.shasha.core.FakeHttp.Companion.route
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class StremioAccountClientTest {
    private fun client(vararg routes: Pair<(String) -> Boolean, Pair<Int, String>>) =
        StremioAccountClient(FakeHttp(routes.toList()).client, "https://api.example.invalid/api/")

    @Test
    fun `login returns a session that hides its key`() = runBlocking {
        val s = client(route("/api/login", "stremio/account_login.json")).login("viewer@example.invalid", "pw")
        assertEquals("fixture-auth-key-0000", s.authKey)
        assertFalse(s.toString().contains("fixture-auth-key"))
        assertFalse(s.toString().contains("viewer@"))
    }

    @Test
    fun `wrong password is an auth failure without the email`() {
        val c = client(route("/api/login", "stremio/account_login_error.json"))
        val e = assertThrows<SourceException.AuthFailed> { runBlocking { c.login("viewer@example.invalid", "pw") } }
        assertFalse(e.message!!.contains("viewer@example.invalid"), e.message)
    }

    @Test
    fun `the real wrong-password answer (2026-12-06) is an auth failure`() {
        val c = client(route("/api/login", "stremio/account_login_wrongpass_real.json"))
        assertThrows<SourceException.AuthFailed> { runBlocking { c.login("viewer@example.invalid", "pw") } }
    }

    @Test
    fun `the answer is read off the caller's thread`() {
        // A screen calls from the main thread, where Android refuses network reads; the body must be read on IO.
        val single = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "caller") }
        val dispatcher = single.asCoroutineDispatcher()
        var readOn = ""
        val fake = FakeHttp(listOf(route("/api/login", "stremio/account_login.json"))).client
        val http = fake.newBuilder().apply {
            interceptors().add(0, okhttp3.Interceptor { chain ->
                val res = chain.proceed(chain.request())
                val bytes = res.body.bytes()
                val body = object : okhttp3.ResponseBody() {
                    override fun contentType() = res.body.contentType()
                    override fun contentLength() = bytes.size.toLong()
                    override fun source(): okio.BufferedSource { readOn = Thread.currentThread().name; return okio.Buffer().write(bytes) }
                }
                res.newBuilder().body(body).build()
            })
        }.build()
        val c = StremioAccountClient(http, "https://api.example.invalid/api/")
        runBlocking(dispatcher) { c.login("viewer@example.invalid", "pw") }
        single.shutdown()
        assertFalse(readOn.isEmpty() || readOn.startsWith("caller"), "body read on $readOn")
    }

    @Test
    fun `addon collection lists manifest urls and skips broken entries`() = runBlocking {
        val c = client(route("addonCollectionGet", "stremio/account_addons.json"))
        val addons = c.addonCollection(StremioSession("k", null))
        assertEquals(listOf("[Addon A]", "[Addon B]"), addons.map { it.name })
        assertEquals("https://addon-a.example.invalid/manifest.json", addons.first().manifestUrl)
    }
}
