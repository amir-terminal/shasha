package app.shasha.core.sports

import app.shasha.core.service.NameNormalizer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BroadcastersTest {
    private fun m(hint: String, name: String) = Broadcasters.matches(hint, Broadcasters.key(name))

    @Test
    fun `whole words in real channel names`() {
        assertTrue(m("bein sports", "AR| beIN SPORTS 1 HD"))
        assertTrue(m("ssc", "SSC 1 HD"))
        assertTrue(m("ssc", "SA: SSC1"))          // number stuck to the name
        assertTrue(m("bein sports", "BEINSPORTS 2")) // spaces left out
        assertTrue(m("thmanyah", "8K: THMANYAH 1 ᴴᴰ"))
        assertTrue(m("bein sports", "ᵁᴴᴰ: beIN Sp⚽rts 1 ˢᵈ"))
    }

    @Test
    fun `no matches inside other words`() {
        assertFalse(m("ssc", "Classic Movies"))
        assertFalse(m("espn", "ESPNEWS ART"))
        assertFalse(m("ssc", "SSCX"))
        assertFalse(m("bein sports", "beIN Movies 1"))
        assertFalse(m("on sport", "Moon Sporting"))
    }

    @Test
    fun `a league's broadcasters make its games likely on those channels`() {
        val home = Team("af:1", "NEOM", "NEO", 0)
        val away = Team("af:2", "Al Kholood", "AKH", 0)
        val g = Game("af:9", SportKind.FOOTBALL, "Saudi Arabia · Pro League", home, away, GameStatus.LIVE, 0L, broadcasterHints = Broadcasters.forLeague("soccer/ksa.1"))
        val ranked = GameChannelRanker.rank(g, listOf(
            ChannelForGame("a", "AR| beIN SPORTS 1", "Sports", emptyList()),
            ChannelForGame("b", "SSC 1 HD", "Sports", emptyList()),
            ChannelForGame("c", "Thmanyah 2", "Sports", emptyList()),
            ChannelForGame("d", "Channel 4", "AR| THMANYAH ⁸ᴷ ⚽", emptyList()), // the group names the broadcaster
        ))
        assertEquals(listOf("b", "c", "d"), ranked.map { it.key })
        assertTrue(ranked.all { it.confidence == ChannelConfidence.LIKELY })
    }

    @Test
    fun `unknown leagues have no hints`() {
        assertTrue(Broadcasters.forLeague("soccer/xyz.9").isEmpty())
    }
}
