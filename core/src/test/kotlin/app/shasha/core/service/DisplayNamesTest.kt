package app.shasha.core.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DisplayNamesTest {

    private fun rows(name: String) = javaClass.getResource("/names/$name")!!.readText().lines()
        .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }

    @Test
    fun `channel names read as people would say them`() {
        rows("channels.tsv").forEach { (raw, text, region, tags) ->
            val c = DisplayNames.channel(raw)
            assertEquals(text, c.text, "text of $raw")
            assertEquals(region.ifEmpty { null }, c.region, "region of $raw")
            assertEquals(tags.split(',').filter { it.isNotEmpty() }.toSet(), c.tags, "tags of $raw")
        }
    }

    @Test
    fun `titles lose prefixes and tags but keep the year`() {
        rows("titles.tsv").forEach { (raw, text) -> assertEquals(text, DisplayNames.title(raw), raw) }
    }
}
