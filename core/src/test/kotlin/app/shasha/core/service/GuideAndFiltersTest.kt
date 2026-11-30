package app.shasha.core.service

import app.shasha.core.model.Programme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EpgIndexTest {
    private fun p(start: Long, stop: Long, title: String) = Programme("c", start, stop, title)
    private val list = listOf(p(100, 200, "A"), p(200, 300, "B"), p(400, 400, "C"), p(600, 700, "D"))

    @Test
    fun `window keeps catch-up days behind and guide days ahead`() {
        val w = EpgIndex.window(10 * 86_400_000L, catchupDays = 3, guideDays = 7)
        assertEquals(7 * 86_400_000L, w.startMs)
        assertEquals(17 * 86_400_000L, w.endMs)
        assertEquals(7 * 86_400_000L, EpgIndex.pruneBefore(10 * 86_400_000L, 3))
    }

    @Test
    fun `now and next`() {
        assertEquals("A", EpgIndex.nowNext(list, 150).now?.title)
        assertEquals("B", EpgIndex.nowNext(list, 150).next?.title)
        assertEquals(0.5f, EpgIndex.nowNext(list, 150).progress(150))
        // Gap between programmes: nothing on now, next is upcoming.
        val gap = EpgIndex.nowNext(list, 350)
        assertNull(gap.now)
        assertEquals("C", gap.next?.title)
        // No stop time: lasts until the next programme.
        val open = EpgIndex.nowNext(list, 500)
        assertEquals("C", open.now?.title)
        assertEquals(600, open.now?.stopMs)
        assertNull(EpgIndex.nowNext(list, 50).now)
        assertEquals("A", EpgIndex.nowNext(list, 50).next?.title)
        assertNull(EpgIndex.nowNext(list, 800).now)
        assertNull(EpgIndex.nowNext(emptyList(), 1).next)
    }
}

class ContentFiltersTest {
    @Test
    fun `flags adult, loops and language prefixes`() {
        assertTrue(ContentFilters.flags("XXX Adults Only").adult)
        assertTrue(ContentFilters.flags("FOR ADULTS +18").adult)
        assertFalse(ContentFilters.flags("Adventure").adult)
        assertTrue(ContentFilters.flags("24/7 Sitcoms").loop)
        assertTrue(ContentFilters.flags("Movies", "Classics 24-7").loop)
        assertEquals("en", ContentFilters.languageOf("UK: Sports"))
        assertEquals("ar", ContentFilters.languageOf("AR | News"))
        assertEquals("fr", ContentFilters.languageOf("|FR| Cinéma"))
        assertEquals("de", ContentFilters.languageOf("DE - Kids"))
        assertNull(ContentFilters.languageOf("News"))
        assertNull(ContentFilters.languageOf("Sports"))
    }

    @Test
    fun `hides only what the user chose, never unknown languages`() {
        val c = CleanupChoices(hideAdult = true, hideLoops = true, hideOtherLanguages = true, keepLanguages = setOf("ar", "en"))
        assertTrue(ContentFilters.hidden(c, "XXX"))
        assertTrue(ContentFilters.hidden(c, "24/7 Cartoons"))
        assertTrue(ContentFilters.hidden(c, "FR: Films"))
        assertFalse(ContentFilters.hidden(c, "AR: Films"))
        assertFalse(ContentFilters.hidden(c, "Local news"))
        assertFalse(ContentFilters.hidden(CleanupChoices(hideAdult = false), "XXX"))
    }
}
