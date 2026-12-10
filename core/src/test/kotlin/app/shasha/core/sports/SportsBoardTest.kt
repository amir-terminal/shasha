package app.shasha.core.sports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The 6.1 Sports screen's evening: three live games, El Clásico and PSG at 21:00, a finished Premier League game. */
class SportsBoardTest {
    private val now = 1_796_500_000_000L
    private val min = 60_000L

    private fun team(id: String) = Team(id, id, id.uppercase(), 0xFFFFFFFF)
    private fun game(id: String, home: String, away: String, inMin: Long, league: String, status: GameStatus = GameStatus.SCHEDULED, sport: SportKind = SportKind.FOOTBALL, round: String? = null) =
        Game(id, sport, "League $league", team(home), team(away), status, now + inMin * min, competitionId = league, round = round)

    private val nassr = game("nassr", "nas", "hil", -71, "spl", GameStatus.LIVE)
    private val arsenal = game("ars", "ars", "che", -67, "pl", GameStatus.LIVE)
    private val dortmund = game("bvb", "bvb", "rbl", -54, "bl", GameStatus.LIVE)
    private val other = game("oth", "x", "y", -30, "zz", GameStatus.LIVE)
    private val clasico = game("clasico", "rma", "bar", 14, "ll", round = "Regular Season - 17")
    private val sevilla = game("sev", "sev", "bet", -140, "ll", GameStatus.FINISHED, round = "Regular Season - 17")
    private val psg = game("psg", "psg", "om", 14, "l1")
    private val city = game("city", "mci", "tot", -200, "pl", GameStatus.FINISHED)
    private val nba = game("nba", "lal", "bos", -40, "nba", GameStatus.LIVE, SportKind.BASKETBALL)
    private val all = listOf(nassr, arsenal, dortmund, other, clasico, sevilla, psg, city, nba)
    private val f = Follows(teams = setOf("rma", "psg", "nas"), competitions = mapOf("pl" to FollowMode.ALL, "bl" to FollowMode.ALL))

    @Test
    fun `tabs are For you, followed sports, then sports with games`() {
        assertEquals(listOf(SportsTab.ForYou, SportsTab.Of(SportKind.FOOTBALL), SportsTab.Of(SportKind.BASKETBALL)), SportsBoard.tabs(listOf(SportKind.FOOTBALL), all))
        assertEquals(listOf(SportsTab.ForYou, SportsTab.Of(SportKind.FIGHT), SportsTab.Of(SportKind.FOOTBALL), SportsTab.Of(SportKind.BASKETBALL)), SportsBoard.tabs(listOf(SportKind.FIGHT), all))
        assertEquals(listOf(SportsTab.ForYou), SportsBoard.tabs(emptyList(), emptyList()))
    }

    @Test
    fun `live cards put your team first, then followed leagues, three at most`() {
        assertEquals(listOf("nassr", "ars", "bvb"), SportsBoard.live(all, SportsTab.ForYou, f, now).map { it.id })
        assertEquals(listOf("nba"), SportsBoard.live(all, SportsTab.Of(SportKind.BASKETBALL), f, now).map { it.id })
        // A sport tab shows games the profile doesn't follow too.
        assertEquals(4, SportsBoard.inTab(all, SportsTab.Of(SportKind.FOOTBALL), f, ).count { it.status == GameStatus.LIVE })
    }

    @Test
    fun `For you is only what you follow, or everything before you follow anything`() {
        assertEquals(setOf("nassr", "ars", "bvb", "clasico", "psg", "city"), SportsBoard.inTab(all, SportsTab.ForYou, f).map { it.id }.toSet())
        assertEquals(all.size, SportsBoard.inTab(all, SportsTab.ForYou, Follows()).size)
    }

    @Test
    fun `the day list groups by league, yours first, without the live cards`() {
        val live = SportsBoard.live(all, SportsTab.ForYou, f, now).map { it.id }.toSet()
        val groups = SportsBoard.groups(all, SportsTab.ForYou, f, except = live)
        assertEquals(listOf("ll", "l1", "pl"), groups.map { it.competitionId })
        assertEquals(listOf("clasico"), groups[0].games.map { it.id }) // Sevilla–Betis isn't followed
        assertEquals("Regular Season - 17", groups[0].round)
        val football = SportsBoard.groups(all, SportsTab.Of(SportKind.FOOTBALL), f, except = live)
        assertEquals(listOf("sev", "clasico"), football.first { it.competitionId == "ll" }.games.map { it.id }) // by kick-off
        assertEquals(listOf("oth"), football.first { it.competitionId == "zz" }.games.map { it.id })
    }

    @Test
    fun `a team's tile shows its live game, else the next one, else its result`() {
        assertEquals("nassr", SportsBoard.gameFor("nas", all, now)?.id)
        assertEquals("clasico", SportsBoard.gameFor("bar", all, now)?.id)
        assertEquals("city", SportsBoard.gameFor("mci", all, now)?.id)
        val later = game("rma2", "sev", "rma", 3 * 24 * 60, "ll")
        assertEquals("clasico", SportsBoard.gameFor("rma", all + later, now)?.id)
        assertNull(SportsBoard.gameFor("juv", all, now))
    }

    @Test
    fun `leaderboards - your driver or golfer first, live next, For you keeps what you follow`() {
        fun field(id: String, sport: SportKind, league: String, inMin: Long, status: GameStatus, vararg who: String) =
            FieldEvent(id, sport, league, league, id, status = status, startMs = now + inMin * min, entries = who.map { FieldEntry(it, it) })
        val race = field("race", SportKind.MOTORSPORT, "racing/f1", 60, GameStatus.SCHEDULED, "racing:1", "racing:2")
        val quali = field("quali", SportKind.MOTORSPORT, "racing/f1", -120, GameStatus.FINISHED, "racing:1")
        val golf = field("golf", SportKind.GOLF, "golf/pga", -300, GameStatus.LIVE, "golf:9")
        val events = listOf(race, quali, golf)
        val fan = Follows(teams = setOf("racing:2"), competitions = mapOf("golf/pga" to FollowMode.ALL))
        assertEquals(listOf("race", "golf"), SportsBoard.fields(events, SportsTab.ForYou, fan).map { it.id })
        assertEquals(listOf("golf", "quali", "race"), SportsBoard.fields(events, SportsTab.ForYou, Follows()).map { it.id })
        assertEquals(listOf("quali", "race"), SportsBoard.fields(events, SportsTab.Of(SportKind.MOTORSPORT), Follows()).map { it.id })
        assertEquals(listOf(SportsTab.ForYou, SportsTab.Of(SportKind.MOTORSPORT), SportsTab.Of(SportKind.GOLF)), SportsBoard.tabs(emptyList(), emptyList(), events))
    }
}
