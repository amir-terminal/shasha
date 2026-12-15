package app.shasha.core.sports

import app.shasha.core.FakeHttp
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneId

class BigGamesTest {
    @Test
    fun `rivalries match in either order and only between football clubs`() {
        assertEquals(Rivalry.EL_CLASICO, BigGames.rivalry("soccer:86", "soccer:83"))
        assertEquals(Rivalry.EL_CLASICO, BigGames.rivalry("soccer:83", "soccer:86"))
        assertEquals(Rivalry.RIYADH_DERBY, BigGames.rivalry("soccer:817", "soccer:929"))
        assertNull(BigGames.rivalry("soccer:86", "soccer:359"))
        assertNull(BigGames.rivalry("basketball/nba:86", "basketball/nba:83"))
    }

    @Test
    fun `a top-of-the-table game is big, with the points between the sides`() {
        assertTrue(BigGames.topClash(TableSpot(1, 45), TableSpot(4, 38)))
        assertFalse(BigGames.topClash(TableSpot(1, 45), TableSpot(5, 38)))
        assertFalse(BigGames.topClash(TableSpot(1, 45), null))
        assertEquals(7, BigGames.gap(TableSpot(1, 45), TableSpot(4, 38)))
        assertNull(BigGames.gap(TableSpot(1), TableSpot(2, 40)))
    }

    @Test
    fun `the feed names rivalries, marks them big and keeps positions, form and meetings`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("v2/day?", "sports/v2_day_big.json")))
        val utc = ZoneId.of("UTC")
        val now = java.time.Instant.parse("2026-12-08T12:00:00Z").toEpochMilli()
        val games = ShashaSports(h.client, "https://proxy.test", emptyMap(), { utc }, { now }).day(LocalDate.of(2026, 12, 8), utc, setOf(SportKind.FOOTBALL))
        val clasico = games.single { it.rivalry != null }
        assertEquals(Rivalry.EL_CLASICO, clasico.rivalry)
        assertTrue(GameTag.DERBY in clasico.tags)
        assertEquals(TableSpot(2, 43), clasico.homeSpot)
        assertEquals(2, clasico.tableGap)
        assertEquals("WWDWW", clasico.homeForm)
        assertEquals(HeadToHead(2, 1, 2), clasico.headToHead)
        assertTrue(EventImportance.isBig(clasico))
        val other = games.single { it.rivalry == null }
        assertNull(other.tableGap, "1st vs 9th: no points line")
        assertFalse(EventImportance.isBig(other))
    }
}
