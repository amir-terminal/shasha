package app.shasha.core.sports

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SportsTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L
    private val home = Team("riverside", "Riverside FC", "RFC", 0xFF2F6FD6)
    private val away = Team("northgate", "Northgate United", "NGU", 0xFFC8423A)
    private val game = Game("g", SportKind.FOOTBALL, "Premier Division", home, away, GameStatus.LIVE, now, broadcasterHints = listOf("sports one"))

    private fun ch(key: String, name: String, group: String?, vararg titles: Pair<String, Long>) =
        ChannelForGame(key, name, group, titles.map { (t, start) -> GuideSlot(t, start, start + 120 * min) })

    @Test
    fun `most confident channels first, then likely, then might`() {
        val ranked = GameChannelRanker.rank(game, listOf(
            ch("a", "Local 7", null, "Evening news" to now),
            ch("b", "Sports Extra", "Sports", "Live: Northgate preview" to now - 10 * min),
            ch("c", "Sports One", "Sports", "Football" to now),
            ch("d", "Sports Two", "Sports", "LIVE Riverside FC v Northgate United" to now - 15 * min),
            ch("e", "Movie Max", null, "Riverside v Northgate" to now + 3 * 60 * min),
        ))
        assertEquals(listOf("d" to ChannelConfidence.IN_GUIDE, "c" to ChannelConfidence.LIKELY, "b" to ChannelConfidence.MIGHT), ranked.map { it.key to it.confidence })
    }

    @Test
    fun `channels prepared once rank every game the same as before`() {
        val channels = listOf(
            ch("c", "Sports One", "Sports", "Football" to now),
            ch("d", "Sports Two", "Sports", "LIVE Riverside FC v Northgate United" to now - 15 * min),
            ch("e", "Movie Max", null, "Riverside v Northgate" to now + 3 * 60 * min),
        )
        val later = game.copy(id = "later", kickoffMs = now + 3 * 60 * min, broadcasterHints = emptyList())
        val prepared = GameChannelRanker.prepare(channels)
        for (g in listOf(game, later)) assertEquals(GameChannelRanker.rank(g, channels), GameChannelRanker.rank(g, prepared))
        assertEquals(listOf("e" to ChannelConfidence.IN_GUIDE), GameChannelRanker.rank(later, prepared).map { it.key to it.confidence })
    }

    @Test
    fun `short team names in the guide count`() {
        val r = GameChannelRanker.rank(game.copy(broadcasterHints = emptyList()), listOf(ch("x", "SP", null, "Riverside vs Northgate" to now)))
        assertEquals(ChannelConfidence.IN_GUIDE, r.single().confidence)
    }

    @Test
    fun `team names count only as whole words in the guide`() {
        val gol = game.copy(home = Team("g", "Gol Gohar", "GG", 0), away = Team("m", "Mes Shahr-e Babak", "MSB", 0), broadcasterHints = emptyList())
        val r = GameChannelRanker.rank(gol, listOf(ch("golf", "Sky Sports Golf", null, "Live Golf: The Masters" to now)))
        assertTrue(r.isEmpty())
    }

    @Test
    fun `fake feed has live, upcoming and finished games around now`() = runBlocking {
        val games = FakeSportsFeed { now }.games(now - 12 * 60 * min, now + 12 * 60 * min)
        assertTrue(games.any { it.status == GameStatus.LIVE && it.involves(setOf("riverside")) })
        assertTrue(games.any { it.status == GameStatus.SCHEDULED })
        assertTrue(games.any { it.status == GameStatus.FINISHED })
    }

    @Test
    fun `stat bars split by share, evenly when both sides are zero`() {
        org.junit.jupiter.api.Assertions.assertEquals(0.58f, GameStat(StatKind.POSSESSION, 58, 42).homeShare, 0.001f)
        org.junit.jupiter.api.Assertions.assertEquals(0.5f, GameStat(StatKind.CORNERS, 0, 0).homeShare, 0.001f)
        org.junit.jupiter.api.Assertions.assertEquals(0.25f, GameStat(StatKind.SHOTS, 1, 3).homeShare, 0.001f)
    }

    @Test
    fun `team names from the provider, never a shared first word alone`() {
        val utd = Team("soccer:360", "Manchester United", "MUN", 0, names = listOf("Man United", "Man Utd"))
        val city = Team("soccer:382", "Manchester City", "MNC", 0, names = listOf("Man City"))
        val names = GameChannelRanker.names(utd)
        assertTrue("man utd" in names && "manchester united" in names)
        assertTrue("manchester" !in names, "Manchester alone would find City")
        assertTrue("hilal" in GameChannelRanker.names(Team("soccer:929", "Al Hilal", "HIL", 0)), "the article left out")
        assertTrue("arsenal" in GameChannelRanker.names(Team("soccer:359", "Arsenal FC", "ARS", 0)), "the club suffix left out")
        val g = Game("g1", SportKind.FOOTBALL, "PL", utd, city, GameStatus.LIVE, now)
        val ranked = GameChannelRanker.rank(g, listOf(
            ch("a", "Sports One", "Sports", "Man Utd v Man City" to now - 15 * min),
            ch("b", "Sports Two", "Sports", "Manchester United Women v Liverpool" to now - 15 * min),
        ))
        assertEquals(listOf("a" to ChannelConfidence.IN_GUIDE, "b" to ChannelConfidence.MIGHT), ranked.map { it.key to it.confidence })
    }

    @Test
    fun `a channel the guide gives to one game is not offered for another at the same time`() {
        val a = Game("a", SportKind.FOOTBALL, "UCL", Team("1", "Barcelona", "BAR", 0), Team("2", "Manchester City", "MNC", 0), GameStatus.LIVE, now, broadcasterHints = listOf("bein sports"))
        val b = Game("b", SportKind.FOOTBALL, "UCL", Team("3", "Bayern Munich", "BAY", 0), Team("4", "Slavia Prague", "SLA", 0), GameStatus.LIVE, now, broadcasterHints = listOf("bein sports"))
        val later = Game("c", SportKind.FOOTBALL, "UCL", Team("5", "Napoli", "NAP", 0), Team("6", "Club Brugge", "BRU", 0), GameStatus.SCHEDULED, now + 5 * 60 * min, broadcasterHints = listOf("bein sports"))
        val channels = GameChannelRanker.prepare(listOf(
            ch("bein1", "beIN SPORTS 1", "Sports", "Barcelona v Manchester City" to now - 15 * min),
            ch("bein2", "beIN SPORTS 2", "Sports"),
        ))
        val all = GameChannelRanker.rankAll(listOf(a, b, later), channels)
        assertEquals(listOf("bein1" to ChannelConfidence.IN_GUIDE, "bein2" to ChannelConfidence.LIKELY), all["a"]!!.map { it.key to it.confidence })
        assertEquals(listOf("bein2"), all["b"]!!.map { it.key }, "beIN 1 shows Barcelona at that time")
        assertEquals(listOf("bein1", "bein2"), all["c"]!!.map { it.key }, "five hours later beIN 1 is free again")
    }

    @Test
    fun `only the best guesses are shown`() {
        fun r(key: String, c: ChannelConfidence) = RankedChannel(key, c)
        val L = ChannelConfidence.LIKELY
        val guesses = listOf(r("l1", L), r("l2", L), r("l3", L), r("m1", ChannelConfidence.MIGHT))
        assertEquals(listOf("l1", "l2"), GameChannelRanker.shortlist(guesses, null).map { it.key }, "two guesses, no Might beside a Likely")
        val sure = listOf(r("c", ChannelConfidence.CONFIRMED), r("g", ChannelConfidence.IN_GUIDE)) + guesses
        assertEquals(listOf("c", "g", "l1"), GameChannelRanker.shortlist(sure, null).map { it.key }, "one guess beside confirmed ones")
        assertEquals(listOf("c", "g", "l1", "l3"), GameChannelRanker.shortlist(sure, "l3").map { it.key }, "the viewer's pick stays")
        val weak = listOf(r("m1", ChannelConfidence.MIGHT), r("m2", ChannelConfidence.MIGHT), r("m3", ChannelConfidence.MIGHT))
        assertEquals(listOf("m1", "m2"), GameChannelRanker.shortlist(weak, null).map { it.key }, "Might when nothing better")
    }

    @Test
    fun `a channel named after the game is confirmed`() {
        val ranked = GameChannelRanker.rank(game, listOf(
            ch("ev", "EVENT | Riverside vs Northgate 20:00", "PPV Events"),
            ch("x", "Riverside TV", null),
        ))
        assertEquals(listOf("ev" to ChannelConfidence.IN_GUIDE), ranked.map { it.key to it.confidence })
    }

    @Test
    fun `the guide description counts when the title only names the competition`() {
        val c = ChannelForGame("d", "Channel 9", null, listOf(GuideSlot("Premier Division", now - 10 * min, now + 110 * min, "Live: Riverside host Northgate United.")))
        assertEquals(listOf("d" to ChannelConfidence.IN_GUIDE), GameChannelRanker.rank(game, listOf(c)).map { it.key to it.confidence })
    }

    @Test
    fun `guide entries far from kick-off do not count`() {
        val c = listOf(
            ch("early", "A", null, "Riverside v Northgate" to now - 3 * 60 * min), // ended long before
            ch("late", "B", null, "Riverside v Northgate" to now + 2 * 60 * min), // a replay later
            ch("block", "C", null, "Riverside v Northgate" to now - 60 * min), // a long block on at kick-off
        )
        assertEquals(listOf("block"), GameChannelRanker.rank(game, c).map { it.key })
    }

    @Test
    fun `broadcaster guesses follow the viewer's languages, then picture quality`() {
        val c = listOf(
            ch("fr", "FR: Sports One HD", "Sports"),
            ch("none", "Sports One", "Sports"),
            ch("ar_sd", "AR| Sports One SD", "Sports"),
            ch("ar_hd", "Sports One FHD AR", "Sports"),
        )
        val ranked = GameChannelRanker.rank(game, c, ChannelPrefs(languages = listOf("ar", "en")))
        assertEquals(listOf("ar_hd", "ar_sd", "none", "fr"), ranked.map { it.key }, "unlabelled comes before another language")
    }

    @Test
    fun `the viewer's pick for a game wins, and their channel for the competition leads its level`() {
        val c = listOf(
            ch("one", "Sports One", "Sports"),
            ch("two", "Sports One 2", "Sports"),
            ch("guide", "Sports Two", "Sports", "LIVE Riverside FC v Northgate United" to now - 15 * min),
        )
        val league = GameChannelRanker.rank(game, c, ChannelPrefs(leaguePicks = mapOf(GameChannelRanker.leagueKey(game) to "two")))
        assertEquals(listOf("guide", "two", "one"), league.map { it.key }, "a remembered channel never beats a confirmed one")
        val picked = GameChannelRanker.rank(game, c, ChannelPrefs(gamePicks = mapOf(game.id to "one")))
        assertEquals("one", picked.first().key)
    }

    @Test
    fun `channel languages from prefixes, trailing codes, words and script`() {
        assertEquals("ar", ChannelLanguages.of("AR| beIN SPORTS 1", null))
        assertEquals("pt", ChannelLanguages.of("Sport TV 1 FHD PT", null))
        assertEquals("ar", ChannelLanguages.of("بي ان سبورت 1", null))
        assertEquals("fr", ChannelLanguages.of("Canal+ Sport", "French Sports"))
        assertEquals(null, ChannelLanguages.of("Sky Sports Main Event", "Sports"))
    }
}
