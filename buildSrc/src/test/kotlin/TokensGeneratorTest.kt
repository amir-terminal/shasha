import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class TokensGeneratorTest {

    @Test
    fun `parses hex and rgba colours`() {
        assertEquals("FF4CC2FF", TokensGenerator.parseColor("#4CC2FF"))
        assertEquals("FF05070A", TokensGenerator.parseColor("#05070a"))
        assertEquals("1FFFFFFF", TokensGenerator.parseColor("rgba(255,255,255,.12)"))
        assertEquals("E60B0F14", TokensGenerator.parseColor("rgba(11,15,20,0.90)"))
        assertEquals("FFF2F5F8", TokensGenerator.parseColor("#F2F5F8 circle, dark text"))
        assertEquals("24FFFFFF", TokensGenerator.parseColor("rgba(255,255,255,.14)"))
        assertNull(TokensGenerator.parseColor("rgba(5,7,10,.80–.86) for utility screens"))
        assertNull(TokensGenerator.parseColor("no colour"))
    }

    @Test
    fun `halves design px and names keys`() {
        assertEquals("48.dp", TokensGenerator.dp(96))
        assertEquals("2.5.dp", TokensGenerator.dp(5))
        assertEquals("GlassRailRest", TokensGenerator.identifier("glass.rail.rest"))
        assertEquals("AccentOnAccent", TokensGenerator.identifier("accent.onAccent"))
    }

    @Test
    fun `generates the real tokens file`() {
        val json = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { it.resolve("design/tokens.json") }.first { it.exists() }.readText()
        val kt = TokensGenerator.generate(json, "x.y")
        assertTrue("val Accent = Color(0xFF4CC2FF)" in kt, kt)
        assertTrue("val GlassRailRest = Color(0x8C080B10)" in kt, kt) // rgba(8,11,16,.55)
        assertTrue("val RailCollapsed = 48.dp" in kt)
        assertTrue("val RingOffset = 2.5.dp" in kt)
        assertTrue("val CardScale = 1.04f" in kt)
        assertTrue("val FocusMs = 120" in kt)
        assertTrue("val Blue = Color(0xFF2F6FD6)" in kt)
        assertFalse("SelectedBg" in kt, "string references are skipped")
        assertFalse("ReduceMotion" in kt)
    }
}
