package app.shasha.core.sports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The 6.2 board's week: Mon 8 to Sun 14 Dec, a Wednesday clash at 21:00. */
class SportsWeekTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val today = LocalDate.of(2026, 12, 8)

    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant().toEpochMilli()
    private fun team(id: String) = Team(id, id, id.uppercase(), 0xFFFFFFFF)
    private fun game(id: String, home: String, away: String, kickoff: Long, league: String, status: GameStatus = GameStatus.SCHEDULED) =
        Game(id, SportKind.FOOTBALL, league, team(home), team(away), status, kickoff, competitionId = league)

    private val nassr = game("nassr", "nas", "itt", at(9, 20), "spl")
    private val madrid = game("rma", "rma", "juv", at(10, 21), "ucl")
    private val psg = game("psg", "psg", "fcb", at(10, 21, 15), "ucl")
    private val arsenal = game("ars", "ars", "rom", at(11, 19, 45), "uel")
    private val dortmund = game("bvb", "bvb", "stu", at(12, 20, 30), "bl")
    private val sevilla = game("sev", "sev", "rma", at(14, 21), "ll")
    private val lateLive = game("late", "nas", "hil", at(7, 23), "spl", GameStatus.LIVE)
    private val notFollowed = game("x", "x", "y", at(9, 18), "zz")
    private val nextWeek = game("next", "rma", "bar", at(15, 21), "ll")
    private val f = Follows(teams = setOf("rma", "psg", "nas"), competitions = mapOf("bl" to FollowMode.ALL, "uel" to FollowMode.ALL))
    private val all = listOf(nassr, madrid, psg, arsenal, dortmund, sevilla, lateLive, notFollowed, nextWeek, madrid)

    @Test
    fun `seven days from today, followed games only, by kick-off`() {
        val w = SportsWeek.build(all, f, today, zone)
        assertEquals((8..14).map { LocalDate.of(2026, 12, it) }, w.days.map { it.date })
        assertEquals(
            listOf(listOf("late"), listOf("nassr"), listOf("rma", "psg"), listOf("ars"), listOf("bvb"), emptyList(), listOf("sev")),
            w.days.map { d -> d.events.map { it.game.id } },
        )
        assertEquals(7, w.events)
    }

    @Test
    fun `your teams are marked, league games aren't`() {
        val w = SportsWeek.build(all, f, today, zone)
        val byId = w.days.flatMap { it.events }.associateBy { it.game.id }
        assertTrue(byId.getValue("rma").mine)
        assertEquals(false, byId.getValue("ars").mine)
    }

    @Test
    fun `your teams starting within half an hour clash, league games and finished games don't`() {
        val w = SportsWeek.build(all, f, today, zone)
        assertEquals(listOf(listOf("rma", "psg")), w.clashes.map { c -> c.games.map { it.id } })
        assertEquals(setOf("rma", "psg"), w.days.flatMap { it.events }.filter { it.clash }.map { it.game.id }.toSet())
        val over = SportsWeek.clashes(listOf(madrid.copy(status = GameStatus.FINISHED), psg), f)
        assertTrue(over.isEmpty())
        // A run is measured from its first kick-off: 21:00, 21:15 and 21:45 are one clash of two, then 21:45 alone.
        val late = game("late2", "nas", "x", at(10, 21, 45), "spl")
        assertEquals(listOf(listOf("rma", "psg")), SportsWeek.clashes(listOf(madrid, psg, late), f).map { c -> c.games.map { it.id } })
    }

    @Test
    fun `nothing followed gives seven empty days`() {
        val w = SportsWeek.build(all, Follows(), today, zone)
        assertEquals(7, w.days.size)
        assertEquals(0, w.events)
        assertTrue(w.clashes.isEmpty())
    }
}
