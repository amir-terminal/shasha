package app.shasha.core.sports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import app.shasha.core.FakeHttp
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneId

class AiringsTest {
    private val home = Team("soccer:359", "Arsenal", "ARS", 0)
    private val away = Team("soccer:349", "AFC Bournemouth", "BOU", 0, names = listOf("Bournemouth"))
    private val game = Game("soccer/eng.1:1", SportKind.FOOTBALL, "Premier League", home, away, GameStatus.SCHEDULED, 0L,
        competitionId = "soccer/eng.1", broadcasterHints = Broadcasters.forLeague("soccer/eng.1"),
        airings = listOf(Airing("beIN SPORTS 1", "beINSports1.qa", "ar"), Airing("beIN SPORTS 1 English", null, "en")))

    private fun same(airing: String, name: String) = GameChannelRanker.sameChannelName(airing, Broadcasters.key(name))

    @Test
    fun `the same channel name and number, wherever the playlist writes it`() {
        assertTrue(same("beIN SPORTS 1", "AR| beIN SPORTS 1 HD"))
        assertTrue(same("beIN SPORTS 1", "beIN Sports1 FHD"))
        assertTrue(same("beIN SPORTS 1 English", "EN: beIN Sports 1"))
        assertFalse(same("beIN SPORTS 1", "AR| beIN SPORTS 10"))
        assertFalse(same("beIN SPORTS 1", "beIN SPORTS 1 MAX"))
        assertFalse(same("beIN SPORTS 1", "beIN SPORTS 2"))
    }

    @Test
    fun `channels the broadcaster lists are confirmed, its others are not guessed`() {
        val ranked = GameChannelRanker.rank(game, listOf(
            ChannelForGame("id", "Sports 1 HD", "Sports", emptyList(), guideId = "beINSports1.qa"), // the guide id says it
            ChannelForGame("ar", "AR| beIN SPORTS 1 HD", "Arabic sports", emptyList()),
            ChannelForGame("en", "EN| beIN SPORTS 1", "Sports", emptyList()),
            ChannelForGame("fr", "FR| beIN SPORTS 1", "Sports", emptyList()), // beIN France: another channel
            ChannelForGame("bare", "beIN SPORTS 1", "Sports", emptyList()),    // no language: maybe
            ChannelForGame("two", "AR| beIN SPORTS 2", "Sports", emptyList()), // beIN said 1, not 2
            ChannelForGame("sky", "UK: Sky Sports Main Event", "Sports", emptyList()),
            // Seen on a real playlist: beIN's English feed under a UK prefix, and beIN Australia's channel 1.
            ChannelForGame("uk", "UK: BEIN SP⚽RTS 1 ENGLISH ᴴᴰ", "UK| SPORTS ᴴᴰ", emptyList(), guideId = "beINSports1En.qa"),
            ChannelForGame("au", "AU: BEIN SPORTS 1 ᴴᴰ", "AU| AUSTRALIA", emptyList(), guideId = "beINSports1.au"),
        )).associate { it.key to it.confidence }
        assertEquals(ChannelConfidence.CONFIRMED, ranked["id"])
        assertEquals(ChannelConfidence.CONFIRMED, ranked["ar"])
        assertEquals(ChannelConfidence.CONFIRMED, ranked["en"])
        assertEquals(ChannelConfidence.LIKELY, ranked["bare"])
        assertEquals(ChannelConfidence.CONFIRMED, ranked["uk"])
        assertTrue(ranked["au"] != ChannelConfidence.CONFIRMED, "beIN Australia is another channel")
        assertFalse("fr" in ranked)
        assertFalse("two" in ranked)
        assertEquals(ChannelConfidence.LIKELY, ranked["sky"], "other broadcasters are still guessed")
    }

    @Test
    fun `without airings nothing changes`() {
        val ranked = GameChannelRanker.rank(game.copy(airings = emptyList()), listOf(ChannelForGame("two", "AR| beIN SPORTS 2", "Sports", emptyList())))
        assertEquals(ChannelConfidence.LIKELY, ranked.single().confidence)
    }

    @Test
    fun `the feed puts the broadcaster's channels on the day's games`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("v2/day?", "sports/v2_day_big.json"), FakeHttp.route("v2/tv?", "sports/v2_tv.json")))
        val utc = ZoneId.of("UTC")
        val games = ShashaSports(h.client, "https://proxy.test", emptyMap(), { utc }, { 0L }).day(LocalDate.of(2026, 12, 8), utc, setOf(SportKind.FOOTBALL))
        assertEquals(listOf(Airing("beIN SPORTS 2", "beINSports2.qa", "ar")), games.single { it.id == "soccer/esp.1:401999001" }.airings)
        assertTrue(games.single { it.id == "soccer/eng.1:401999002" }.airings.isEmpty())
        assertTrue(h.requested.any { "v2/tv?date=2026-12-08" in it })
    }
}
