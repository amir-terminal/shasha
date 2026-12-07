package app.shasha.core.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SearchIndexTest {
    private fun q(text: String) = SearchIndex.query(text)!!

    @Test
    fun `queries are folded into words and blank ones are nothing`() {
        assertEquals(listOf("cafe", "news"), q("  Café, NEWS!").words)
        assertNull(SearchIndex.query("   "))
        assertNull(SearchIndex.query("?!"))
        assertEquals(listOf("a", "b", "c", "d", "e"), q("a b c d e f g").words)
        assertEquals("news", q("bbc news").probe)
    }

    @Test
    fun `words must start a word of the name`() {
        val news = SearchIndex.key("UK: Sky News HD")
        assertTrue(SearchIndex.matches(news, q("new")))
        assertTrue(SearchIndex.matches(news, q("news sky")))
        assertFalse(SearchIndex.matches(SearchIndex.key("Renewal"), q("new")))
        assertFalse(SearchIndex.matches(news, q("news bbc")))
    }

    @Test
    fun `arabic letter variants and accents match`() {
        assertTrue(SearchIndex.matches(SearchIndex.key("قناة الجزيرة"), q("قناه")))
        assertTrue(SearchIndex.matches(SearchIndex.key("أخبار"), q("اخبار")))
        assertTrue(SearchIndex.matches(SearchIndex.key("Les Misérables"), q("miserables")))
    }

    @Test
    fun `whole name first, then names starting with the query, then the rest in their order`() {
        val names = listOf("Business News", "Sky News", "News", "News 24", "World News Tonight", "Newsround")
        val ranked = SearchIndex.rank(names, q("news")) { SearchIndex.key(it) }
        assertEquals(listOf("News", "News 24", "Newsround", "Business News", "Sky News", "World News Tonight"), ranked)
    }

    @Test
    fun `like pattern looks for a word start and escapes wildcards`() {
        assertEquals("% news%", SearchIndex.likePattern(q("news")))
        assertEquals("% 100\\%%", SearchIndex.likePattern(SearchIndex.Query("100%", listOf("100%"))))
        assertEquals("% a\\_b%", SearchIndex.likePattern(SearchIndex.Query("a_b", listOf("a_b"))))
    }

    @Test
    fun `library query filters on the search key and stremio search catalogs are recognised`() {
        val w = LibraryQuery.where(LibraryFilter(app.shasha.core.model.VodType.MOVIE, search = SearchIndex.likePattern(q("bein"))), 0)
        assertTrue(w.sql.contains("(' ' || searchKey) LIKE ? ESCAPE '\\'"), w.sql)
        assertTrue("% bein%" in w.args)
        val searchOnly = app.shasha.core.model.StremioCatalog("movie", "s", "Search", listOf(app.shasha.core.model.StremioCatalogExtra("search", true, emptyList())))
        val needsGenre = searchOnly.copy(extra = searchOnly.extra + app.shasha.core.model.StremioCatalogExtra("genre", true, emptyList()))
        val noSearch = searchOnly.copy(extra = emptyList())
        assertTrue(CatalogPaging.searchable(searchOnly))
        assertFalse(CatalogPaging.searchable(needsGenre))
        assertFalse(CatalogPaging.searchable(noSearch))
        assertEquals(mapOf("search" to "bein"), CatalogPaging.searchExtra(" bein "))
    }
}
