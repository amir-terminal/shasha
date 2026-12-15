package app.shasha.core.sports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FollowCatalogTest {
    @Test
    fun `ids match the feeds and are unique`() {
        val ids = FollowCatalog.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(FollowCatalog.FOOTBALL.all { it.id.startsWith("soccer/") })
        assertTrue(FollowCatalog.BASKETBALL.all { it.id.startsWith("basketball/") })
        assertEquals(FollowMode.BIG_ONLY, FollowCatalog.byId("soccer/uefa.champions")!!.defaultMode)
        // Every old id converts to one in the catalogue.
        assertTrue(FollowCatalog.FROM_API_SPORTS.values.all { FollowCatalog.byId(it) != null })
    }

    @Test
    fun `the viewer's own league comes first`() {
        assertEquals("soccer/ksa.1", FollowCatalog.football(TeamDirectory.region("SA")).first().id)
        assertEquals("soccer/eng.1", FollowCatalog.football(TeamDirectory.region("US")).first().id)
        assertEquals(null, TeamDirectory.region("EG"), "no Egyptian league on ESPN")
        assertEquals("soccer/eng.1", FollowCatalog.football(null).first().id)
        assertEquals(FollowCatalog.FOOTBALL.size, FollowCatalog.football(TeamDirectory.region("SA")).size)
    }

    @Test
    fun `search finds leagues and tournaments by a word start`() {
        assertEquals(listOf("La Liga"), FollowCatalog.search("liga").map { it.name })
        assertTrue(FollowCatalog.search("saudi").any { it.id == "soccer/ksa.1" })
        assertTrue(FollowCatalog.search("cup").map { it.name }.containsAll(listOf("World Cup", "Asian Cup")))
        assertTrue(FollowCatalog.search("x").isEmpty())
    }

    @Test
    fun `main sport first, then the other followed sports`() {
        assertEquals(listOf(SportKind.FOOTBALL, SportKind.BASKETBALL), FollowCatalog.sports(listOf(SportKind.BASKETBALL), listOf("soccer/fifa.world")))
        assertEquals(listOf(SportKind.BASKETBALL), FollowCatalog.sports(emptyList(), listOf("basketball/nba")))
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
        assertEquals(java.time.LocalDate.of(2026, 12, 12) to java.time.LocalDate.of(2026, 12, 14), FollowCatalog.roundDates("20261212-20261214"))
        assertEquals(null, FollowCatalog.roundDates("Regular Season - 17"))
    }

    @Test
    fun `provider ids tell their sport`() {
        assertEquals(SportKind.FOOTBALL, FollowCatalog.sportOfId("soccer:359"))
        assertEquals(SportKind.FIGHT, FollowCatalog.sportOfId("boxing/pro:anthony-joshua-q573463"), "boxers sit with the fighters")
        assertTrue(FollowCatalog.isPerson("boxing/pro:anthony-joshua-q573463"), "a boxer has a profile")
        assertTrue(FollowCatalog.isOldId("boxing/pro:13936") && !FollowCatalog.isPerson("boxing/pro:13936"), "boxers by number are converted")
        assertEquals(SportKind.FOOTBALL, FollowCatalog.sportOfId("soccer/eng.1:401879212"))
        assertEquals(SportKind.ICE_HOCKEY, FollowCatalog.sportOfId("hockey/nhl:20"))
        assertEquals(SportKind.BASKETBALL, FollowCatalog.sportOfId("basketball/nba"))
        assertEquals(SportKind.AMERICAN_FOOTBALL, FollowCatalog.sportOfId("football/nfl:12"))
        assertTrue(FollowCatalog.isOldId("af:541") && FollowCatalog.isOldId("as-hockey:57") && !FollowCatalog.isOldId("soccer:359"))
        assertEquals(null, FollowCatalog.sportOfId("riverside"))
    }

    @Test
    fun `fighters and tennis players have their own tabs and sports`() {
        assertEquals(SportKind.FIGHT, FollowCatalog.sportOfId("mma/ufc:3332412"))
        assertEquals(SportKind.TENNIS, FollowCatalog.sportOfId("tennis/atp:3623"))
        assertEquals(FollowTab.MMA, FollowCatalog.tabOf(SportKind.FIGHT))
        assertEquals(FollowTab.TENNIS, FollowCatalog.tabOf(SportKind.TENNIS))
        assertEquals(listOf("tennis/atp", "tennis/wta"), FollowCatalog.TENNIS.map { it.id })
        assertEquals(SportKind.FIGHT, FollowCatalog.byId("mma/ufc")!!.sport)
    }
}
