package app.shasha.core.sports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class MatchSheetTest {
    private fun team(id: String) = Team(id, id, id.uppercase(), 0xFFFFFFFF)
    private val events = listOf(
        GameEvent(34, "rma", "Reyes"), GameEvent(12, "rma", "Four", EventKind.YELLOW_CARD),
        GameEvent(51, "bar", "Six", EventKind.YELLOW_CARD), GameEvent(46, "bar", "Sub", EventKind.SUBSTITUTION),
    )
    private val g = Game("g", SportKind.FOOTBALL, "Liga", team("rma"), team("bar"), GameStatus.LIVE, 0L, minute = 58, homeScore = 1, awayScore = 0, events = events)

    @Test
    fun `the line runs from kick-off to the clock with goals and cards on it`() {
        assertEquals(58, MatchSheet.endMinute(g))
        val m = MatchSheet.marks(g)
        assertEquals(listOf(12, 34, 51), m.map { it.event.minute })
        assertEquals(34f / 58, m[1].at, 1e-4f)
        assertEquals(45f / 58, MatchSheet.halfAt(g)!!, 1e-4f)
        assertNull(MatchSheet.halfAt(g.copy(minute = 30, events = emptyList())))
        assertTrue(MatchSheet.marks(g.copy(status = GameStatus.SCHEDULED)).isEmpty())
        assertEquals(90, MatchSheet.endMinute(g.copy(status = GameStatus.FINISHED)))
        // The feed's clock can lag its own events.
        assertEquals(51, MatchSheet.endMinute(g.copy(minute = 40)))
    }

    @Test
    fun `key moments newest first`() {
        assertEquals(listOf(51, 46, 34, 12), MatchSheet.moments(g).map { it.minute })
    }

    private fun row(rank: Int, id: String, group: String? = null) = TableRow(rank, team(id), 10, 5, 3, 2, 4, 18, "", null, group)

    @Test
    fun `the table shows both teams with their neighbours`() {
        val rows = (1..20).map { row(it, "t$it") }
        assertEquals(listOf(1, 2, 3, 4, 5, 6), MatchSheet.tableAround(rows, listOf("t1", "t2")).map { it.rank })
        assertEquals(listOf(2, 3, 4, 9, 10, 11), MatchSheet.tableAround(rows, listOf("t3", "t10")).map { it.rank })
        assertEquals(listOf(15, 16, 17, 18, 19, 20), MatchSheet.tableAround(rows, listOf("t20")).map { it.rank })
        assertEquals(listOf(1, 2, 3, 4, 5, 6), MatchSheet.tableAround(rows, listOf("nobody")).map { it.rank })
        val cup = listOf(row(1, "a", "A"), row(2, "b", "A"), row(1, "c", "B"), row(2, "d", "B"))
        assertEquals(listOf("c", "d"), MatchSheet.tableAround(cup, listOf("d")).map { it.team.id })
    }

    @Test
    fun `line-up and event names match by surname and initial`() {
        assertTrue(MatchSheet.samePlayer("R. Vargas", "Rubén Vargas"))
        assertTrue(MatchSheet.samePlayer("Ángel Recio", "Angel Recio Gutiérrez"))
        assertTrue(MatchSheet.samePlayer("Kike Salas", "kike salas"))
        assertTrue(MatchSheet.samePlayer("Chupe", "Chupe"))
        assertFalse(MatchSheet.samePlayer("R. Vargas", "Ruben Varga"))
        assertFalse(MatchSheet.samePlayer("J. Vargas", "Rubén Vargas"))
        assertFalse(MatchSheet.samePlayer("", "Rubén Vargas"))
    }
}
