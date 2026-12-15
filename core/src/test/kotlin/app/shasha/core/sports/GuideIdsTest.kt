package app.shasha.core.sports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class GuideIdsTest {
    @Test
    fun `guide ids in the community form give a family and a country`() {
        assertEquals(GuideId("beinsports1en", "qa"), GuideId.parse("beINSports1En.qa"))
        assertEquals(GuideId("canalplussport", "fr"), GuideId.parse("CanalPlusSport.fr@HD"))
        assertEquals(GuideId("canalplussport", "fr"), GuideId.parse("Canal+Sport.fr"))
        assertNull(GuideId.parse("12345"))
        assertNull(GuideId.parse("bein1"))
        assertNull(GuideId.parse(null))
    }

    @Test
    fun `the language from the id, else from its country`() {
        assertEquals("en", GuideId.languageOf(GuideId.parse("beINSports1En.qa")!!))
        assertEquals("ar", GuideId.languageOf(GuideId.parse("beINSports1.qa")!!))
        assertEquals("ar", GuideId.languageOf(GuideId.parse("alkassseven.qa")!!)) // "…ven" is not English
        assertEquals("fr", GuideId.languageOf(GuideId.parse("BeinSports1.fr")!!))
    }

    @Test
    fun `rights by country`() {
        fun v(league: String?, id: String) = Rights.verdict(league, GuideId.parse(id))
        assertEquals(Rights.Verdict.YES, v("soccer/eng.1", "beINSports1.qa"))
        assertEquals(Rights.Verdict.NO, v("soccer/eng.1", "BeinSports1.fr"), "beIN France doesn't have the Premier League")
        assertEquals(Rights.Verdict.YES, v("soccer/eng.1", "canalpluspremierleague.fr"))
        assertEquals(Rights.Verdict.YES, v("soccer/eng.1", "SkySportsFootball.uk"))
        assertEquals(Rights.Verdict.NO, v("soccer/eng.1", "SkySportsNews.uk"), "news never shows games")
        assertEquals(Rights.Verdict.NO, v("soccer/eng.1", "beINSportsNews.qa"))
        assertEquals(Rights.Verdict.NO, v("soccer/eng.1", "SuperSportRugby.za"), "another sport")
        assertEquals(Rights.Verdict.NO, v("soccer/uefa.champions", "ParamountNetwork.us"), "Paramount+, not the TV network")
        assertEquals(Rights.Verdict.YES, v("soccer/uefa.champions", "CBSSportsNetwork.us"))
        assertEquals(Rights.Verdict.YES, v("soccer/ksa.1", "thmanyah1.sa"))
        assertEquals(Rights.Verdict.NO, v("soccer/ksa.1", "beINSports1.qa"))
        assertEquals(Rights.Verdict.UNKNOWN, v("soccer/eng.1", "StarSports1.in"), "country not in the table")
        assertEquals(Rights.Verdict.UNKNOWN, v("soccer/eng.1", "bein1"))
        assertEquals(Rights.Verdict.UNKNOWN, v(null, "beINSports1.qa"))
    }

    @Test
    fun `guide ids sharpen broadcaster guesses`() {
        val g = Game("e:1", SportKind.FOOTBALL, "Premier League", Team("a", "Northgate", "NOR", 0), Team("b", "Riverside", "RIV", 0),
            GameStatus.SCHEDULED, 0L, broadcasterHints = Broadcasters.forLeague("soccer/eng.1"), competitionId = "soccer/eng.1")
        val channels = listOf(
            ChannelForGame("frbein", "FR: BEIN SPORTS 1 HEVC", "FR| FRANCE", emptyList(), "BeinSports1.fr"),
            ChannelForGame("plain", "AR: beIN SPORTS 2", "AR| BEIN", emptyList()),
            ChannelForGame("mena", "8K: beIN SP⚽RTS 1 ᴴᴰ", "AR| BEIN SPORTS", emptyList(), "beINSports1.qa"),
            ChannelForGame("canal", "FR: CANAL+ PREMIER LEAGUE", "FR| FRANCE", emptyList(), "canalpluspremierleague.fr"),
            ChannelForGame("news", "UK: SKY SPORTS NEWS", "UK| SPORT", emptyList(), "SkySportsNews.uk"),
        )
        val ranked = GameChannelRanker.rank(g, channels, ChannelPrefs(languages = listOf("ar")))
        assertEquals(listOf("mena", "canal", "plain"), ranked.map { it.key })
        assertEquals(setOf(ChannelConfidence.LIKELY), ranked.map { it.confidence }.toSet())
    }
}
