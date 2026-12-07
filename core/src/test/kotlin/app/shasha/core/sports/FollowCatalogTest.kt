package app.shasha.core.sports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FollowCatalogTest {
    @Test
    fun `ids match the feeds and are unique`() {
        val ids = FollowCatalog.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(FollowCatalog.FOOTBALL.all { it.id.startsWith(ApiFootballFeed.ID_PREFIX) })
        assertTrue(FollowCatalog.FOOTBALL.all { it.id.removePrefix("af:").toInt() in ApiFootballFeed.PRIORITY })
        assertEquals(FollowMode.BIG_ONLY, FollowCatalog.byId("af:2")!!.defaultMode)
    }

    @Test
    fun `the viewer's own league comes first`() {
        assertEquals("af:307", FollowCatalog.football(TeamDirectory.region("SA")).first().id)
        assertEquals("af:39", FollowCatalog.football(TeamDirectory.region("US")).first().id)
        assertEquals("af:39", FollowCatalog.football(null).first().id)
        assertEquals(FollowCatalog.FOOTBALL.size, FollowCatalog.football(TeamDirectory.region("SA")).size)
    }

    @Test
    fun `search finds leagues and tournaments by a word start`() {
        assertEquals(listOf("La Liga"), FollowCatalog.search("liga").map { it.name })
        assertTrue(FollowCatalog.search("saudi").any { it.id == "af:307" })
        assertTrue(FollowCatalog.search("cup").map { it.name }.containsAll(listOf("World Cup", "Asian Cup")))
        assertTrue(FollowCatalog.search("x").isEmpty())
    }

    @Test
    fun `main sport first, then the other followed sports`() {
        assertEquals(listOf(SportKind.FOOTBALL, SportKind.BASKETBALL), FollowCatalog.sports(listOf(SportKind.BASKETBALL), listOf("af:1")))
        assertEquals(listOf(SportKind.BASKETBALL), FollowCatalog.sports(emptyList(), listOf("as-basketball:12")))
        assertEquals(listOf(SportKind.FOOTBALL, SportKind.FIGHT), FollowCatalog.sports(listOf(SportKind.FIGHT, SportKind.FOOTBALL), emptyList()))
        assertTrue(FollowCatalog.sports(emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun `round names become big-game tags`() {
        assertEquals(setOf(GameTag.FINAL), FollowCatalog.tagsOfRound("Final"))
        assertEquals(setOf(GameTag.KNOCKOUT), FollowCatalog.tagsOfRound("Semi-finals"))
        assertEquals(setOf(GameTag.KNOCKOUT), FollowCatalog.tagsOfRound("Quarter-finals"))
        assertEquals(setOf(GameTag.KNOCKOUT), FollowCatalog.tagsOfRound("Round of 16"))
        assertEquals(setOf(GameTag.KNOCKOUT), FollowCatalog.tagsOfRound("Knockout Round Play-offs"))
        assertTrue(FollowCatalog.tagsOfRound("Regular Season - 15").isEmpty())
        assertTrue(FollowCatalog.tagsOfRound("Group A").isEmpty())
        assertTrue(FollowCatalog.tagsOfRound(null).isEmpty())
    }

    @Test
    fun `league rounds give the matchday, cup rounds don't`() {
        assertEquals(17, FollowCatalog.matchday("Regular Season - 17"))
        assertEquals(null, FollowCatalog.matchday("Quarter-finals"))
        assertEquals(null, FollowCatalog.matchday("Regular Season - x"))
        assertEquals(null, FollowCatalog.matchday(null))
    }

    @Test
    fun `provider ids tell their sport`() {
        assertEquals(SportKind.FOOTBALL, FollowCatalog.sportOfId("af:541"))
        assertEquals(SportKind.ICE_HOCKEY, FollowCatalog.sportOfId("as-hockey:57"))
        assertEquals(SportKind.BASKETBALL, FollowCatalog.sportOfId("as-basketball:12"))
        assertEquals(null, FollowCatalog.sportOfId("riverside"))
    }
}
