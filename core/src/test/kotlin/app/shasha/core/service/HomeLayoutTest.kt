package app.shasha.core.service

import app.shasha.core.sports.SportKind
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

class HomeLayoutTest {
    private val chapters = listOf(HomeChapter.SPORTS, HomeChapter.CONTINUE, HomeChapter.LIVE, HomeChapter.MOVIES)
    private val foot = HomeRowId.Sport(SportKind.FOOTBALL)
    private val mma = HomeRowId.Sport(SportKind.FIGHT)
    private val cont = HomeRowId.Chapter(HomeChapter.CONTINUE)

    @Test fun defaultsOpenSportsIntoOneRowPerSport() {
        val d = HomeLayouts.defaults(chapters, listOf(SportKind.FOOTBALL, SportKind.FIGHT))
        assertEquals(listOf("s:FOOTBALL", "s:FIGHT", "c:CONTINUE", "c:LIVE", "c:MOVIES"), d.map { it.id.key })
        assertEquals(RowShow.ALWAYS, d[0].show)
        assertEquals(RowShow.WHEN_ON, d[1].show)
    }

    @Test fun encodeAndDecodeRoundTrip() {
        val l = HomeLayout(listOf(HomeRowPref(cont, RowShow.HIDDEN), HomeRowPref(mma, RowShow.DURING_EVENT)), autoBigNights = false, hideScores = true)
        assertEquals(l, HomeLayout.decode(l.encode()))
        assertEquals(HomeLayout(), HomeLayout.decode(null))
        assertEquals(HomeLayout(), HomeLayout.decode("garbage"))
        // Unknown rows (a chapter removed in a later version) are skipped, not fatal.
        assertEquals(listOf(cont), HomeLayout.decode("v1;1111;c:GONE=ALWAYS;c:CONTINUE=ALWAYS").rows.map { it.id })
    }

    @Test fun mergeKeepsSavedOrderAndSlotsNewRowsAfterTheirNeighbour() {
        val defaults = HomeLayouts.defaults(chapters, listOf(SportKind.FOOTBALL, SportKind.FIGHT))
        val saved = listOf(HomeRowPref(cont, RowShow.ALWAYS), HomeRowPref(foot, RowShow.ALWAYS), HomeRowPref(HomeRowId.Chapter(HomeChapter.MOVIES), RowShow.HIDDEN))
        val m = HomeLayouts.merge(saved, defaults)
        // MMA is new: it follows Football, as in Home's order; Live follows Continue watching.
        assertEquals(listOf("c:CONTINUE", "c:LIVE", "s:FOOTBALL", "s:FIGHT", "c:MOVIES"), m.map { it.id.key })
        assertEquals(RowShow.HIDDEN, m.last().show)
        // A saved row Home no longer has is dropped.
        assertEquals(defaults.size, HomeLayouts.merge(saved + HomeRowPref(HomeRowId.Chapter(HomeChapter.KIDS), RowShow.ALWAYS), defaults).size)
    }

    @Test fun modesDecideVisibility() {
        val empty = RowState(hasContent = false)
        val on = RowState(hasContent = true)
        val live = RowState(hasContent = true, live = true)
        assertTrue(HomeLayouts.visible(HomeRowPref(foot, RowShow.ALWAYS), empty))
        assertFalse(HomeLayouts.visible(HomeRowPref(cont, RowShow.ALWAYS), empty), "an empty chapter never shows")
        assertFalse(HomeLayouts.visible(HomeRowPref(mma, RowShow.WHEN_ON), empty))
        assertTrue(HomeLayouts.visible(HomeRowPref(mma, RowShow.WHEN_ON), on))
        assertFalse(HomeLayouts.visible(HomeRowPref(mma, RowShow.DURING_EVENT), on))
        assertTrue(HomeLayouts.visible(HomeRowPref(mma, RowShow.DURING_EVENT), live))
        assertFalse(HomeLayouts.visible(HomeRowPref(foot, RowShow.HIDDEN), live))
    }

    @Test fun moveAndCycle() {
        val rows = HomeLayouts.defaults(chapters, listOf(SportKind.FOOTBALL))
        assertEquals(listOf("c:CONTINUE", "s:FOOTBALL"), HomeLayouts.move(rows, 0, 1).take(2).map { it.id.key })
        assertEquals(rows, HomeLayouts.move(rows, 0, -1))
        assertEquals(RowShow.WHEN_ON, RowShow.ALWAYS.next(sport = true))
        assertEquals(RowShow.ALWAYS, RowShow.HIDDEN.next(sport = true))
        assertEquals(RowShow.HIDDEN, RowShow.ALWAYS.next(sport = false))
        assertEquals(RowShow.ALWAYS, RowShow.HIDDEN.next(sport = false))
    }
}
