package app.shasha.core.cast

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PhoneProtocolTest {

    @Test
    fun `parses the phone messages`() {
        assertEquals(PhoneEvent.Field("server", "http://a.example:80"), PhoneProtocol.parse("""{"type":"field","id":"server","value":"http://a.example:80"}"""))
        assertEquals(PhoneEvent.Action("next"), PhoneProtocol.parse("""{"type":"action","id":"next"}"""))
        assertEquals(PhoneEvent.Text("hello"), PhoneProtocol.parse("""{"type":"text","text":"hello"}"""))
        assertEquals(PhoneEvent.Key("ok", longPress = true), PhoneProtocol.parse("""{"type":"key","key":"ok","longPress":true}"""))
        assertEquals(PhoneEvent.Key("up"), PhoneProtocol.parse("""{"type":"key","key":"up","extra":1}"""))
    }

    @Test
    fun `refuses unknown and malformed messages`() {
        assertNull(PhoneProtocol.parse("not json"))
        assertNull(PhoneProtocol.parse("[]"))
        assertNull(PhoneProtocol.parse("""{"type":"key","key":"power"}"""))
        assertNull(PhoneProtocol.parse("""{"type":"field","id":"","value":"x"}"""))
        assertNull(PhoneProtocol.parse("""{"type":"field","id":"a"}"""))
        assertNull(PhoneProtocol.parse("""{"type":"text","text":"${"x".repeat(PhoneProtocol.MAX_TEXT + 1)}"}"""))
        assertNull(PhoneProtocol.parse("""{"type":"send","url":"x"}"""))
        assertNull(PhoneProtocol.parse("""{"type":{"a":1}}"""))
    }

    @Test
    fun `hello carries the token`() {
        assertEquals("abc", PhoneProtocol.helloToken("""{"type":"hello","token":"abc"}"""))
        assertNull(PhoneProtocol.helloToken("""{"type":"text","text":"abc"}"""))
        assertNull(PhoneProtocol.helloToken("nope"))
    }

    @Test
    fun `form state is compact json`() {
        val form = PhoneForm(
            screen = "setup", step = 2, steps = 9, title = "Add your first source",
            fields = listOf(
                PhoneField("server", FieldKind.URL, "Server", value = "http://a.example"),
                PhoneField("password", FieldKind.PASSWORD, "Password", filled = true),
            ),
            actions = listOf(PhoneAction("next", "Add & continue", primary = true)),
        )
        val s = PhoneProtocol.state(form)
        assertTrue(s.startsWith("""{"type":"form","form":{"screen":"setup""""))
        assertTrue(""""kind":"password"""" in s)
        assertTrue(""""filled":true""" in s)
        assertFalse(""""placeholder"""" in s)
    }

    @Test
    fun `groups, option descriptions and step names are sent only when set`() {
        val plain = PhoneProtocol.state(PhoneForm(screen = "setup", fields = listOf(PhoneField("a", FieldKind.CHOICE, "A", options = listOf(PhoneOption("x", "X"))))))
        assertFalse(""""group"""" in plain)
        assertFalse(""""sub"""" in plain)
        assertFalse(""""stepLabels"""" in plain)
        val rich = PhoneProtocol.state(
            PhoneForm(
                screen = "setup", stepLabels = listOf("Language", "Sources"),
                fields = listOf(PhoneField("name:0", FieldKind.TEXT, "Name", group = "Profile 1", options = listOf(PhoneOption("x", "X", sub = "Most providers")))),
            ),
        )
        assertTrue(""""stepLabels":["Language","Sources"]""" in rich)
        assertTrue(""""group":"Profile 1"""" in rich)
        assertTrue(""""sub":"Most providers"""" in rich)
    }
}
