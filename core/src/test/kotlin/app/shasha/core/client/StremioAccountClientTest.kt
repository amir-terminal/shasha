package app.shasha.core.client

import app.shasha.core.FakeHttp
import app.shasha.core.FakeHttp.Companion.route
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
    fun `addon collection lists manifest urls and skips broken entries`() = runBlocking {
        val c = client(route("addonCollectionGet", "stremio/account_addons.json"))
        val addons = c.addonCollection(StremioSession("k", null))
        assertEquals(listOf("[Addon A]", "[Addon B]"), addons.map { it.name })
        assertEquals("https://addon-a.example.invalid/manifest.json", addons.first().manifestUrl)
    }
}
