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
}
