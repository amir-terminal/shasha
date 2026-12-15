import groovy.json.JsonSlurper

/**
 * Turns design/tokens.json into Kotlin (`Tokens.kt`). Design px are halved for dp.
 *
 * Generated: colours, radii, spacing, focus, motion and remote-key colours.
 * Not generated: type (the Style guide 09-01 is the source of truth for the scale, see Type.kt)
 * and scrims (CSS gradient strings, implemented in Backdrop).
 */
object TokensGenerator {

    fun generate(json: String, packageName: String): String {
        @Suppress("UNCHECKED_CAST")
        val root = JsonSlurper().parseText(json) as Map<String, Any?>
        val out = StringBuilder()
        out.appendLine("// Generated from design/tokens.json by buildSrc/TokensGenerator. Do not edit.")
        out.appendLine("package $packageName")
        out.appendLine()
        out.appendLine("import androidx.compose.ui.graphics.Color")
        out.appendLine("import androidx.compose.ui.unit.dp")
        out.appendLine()
        out.appendLine("object Tokens {")

        section(out, "Colors", map(root["color"])) { _, v -> parseColor(v.toString())?.let { "Color(0x$it)" } }
        section(out, "Radius", map(root["radius"])) { _, v -> dp(v) }
        section(out, "Space", map(root["space"])) { _, v -> dp(v) }
        section(out, "Focus", map(root["focus"])) { k, v ->
            when {
                k == "ringColor" -> parseColor(v.toString())?.let { "Color(0x$it)" }
                k == "cardScale" -> "${(v as Number).toFloat()}f"
                v is Number -> dp(v)
                else -> null
            }
        }
        section(out, "Motion", map(root["motion"])) { _, v -> if (v is Number) "${v.toInt()}" else null }
        section(out, "RemoteKeys", map(root["remoteKeys"])) { _, v -> parseColor(v.toString())?.let { "Color(0x$it)" } }

        out.appendLine("}")
        return out.toString()
    }

    private inline fun section(out: StringBuilder, name: String, values: Map<String, Any?>, value: (String, Any) -> String?) {
        out.appendLine("    object $name {")
        for ((k, v) in values) {
            if (v == null) continue
            val expr = value(k, v) ?: continue
            out.appendLine("        val ${identifier(k)} = $expr")
        }
        out.appendLine("    }")
    }

    @Suppress("UNCHECKED_CAST")
    private fun map(v: Any?): Map<String, Any?> = (v as? Map<String, Any?>) ?: emptyMap()

    /** Design px → dp (÷ 2). */
    fun dp(v: Any): String? {
        val n = (v as? Number)?.toDouble() ?: return null
        val half = n / 2
        return if (half == Math.floor(half)) "${half.toLong()}.dp" else "$half.dp"
    }

    /** "surface.rail" → "SurfaceRail", "glass.rail.rest" → "GlassRailRest". */
    fun identifier(key: String): String =
        key.split('.', '-', '_').filter { it.isNotEmpty() }.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }

    private val hex = Regex("""#([0-9a-fA-F]{6})\b""")
    private val rgba = Regex("""rgba\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*([\d.]+)\s*\)""")

    /**
     * Returns ARGB hex (8 digits) for the first `#RRGGBB` or `rgba(r,g,b,a)` in [text], or null.
     * Ranges such as "rgba(5,7,10,.80–.86)" don't match and are skipped.
     */
    fun parseColor(text: String): String? {
        val r = rgba.find(text)
        val h = hex.find(text)
        if (r != null && (h == null || r.range.first < h.range.first)) {
            val (rr, gg, bb, a) = r.destructured
            val alpha = Math.round(a.toDouble().coerceIn(0.0, 1.0) * 255).toInt()
            return "%02X%02X%02X%02X".format(alpha, rr.toInt(), gg.toInt(), bb.toInt())
        }
        if (h != null) return "FF" + h.groupValues[1].uppercase()
        return null
    }
}
