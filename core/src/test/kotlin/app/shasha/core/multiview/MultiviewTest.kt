package app.shasha.core.multiview

import app.shasha.core.multiview.Direction.DOWN
import app.shasha.core.multiview.Direction.LEFT
import app.shasha.core.multiview.Direction.RIGHT
import app.shasha.core.multiview.Direction.UP
import app.shasha.core.multiview.MultiviewLayout.GRID
import app.shasha.core.multiview.MultiviewLayout.MAIN
import app.shasha.core.multiview.MultiviewLayout.SIDE
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiviewTest {

    @Test
    fun `fill starts with the channel playing, then live games, then favourites, no repeats`() {
        assertEquals(listOf("a", "g1", "g2", "f1"), Multiview.fill("a", listOf("g1", "a", "g2"), listOf("g2", "f1", "f2")))
        assertEquals(listOf("g1"), Multiview.fill(null, listOf("g1"), emptyList()))
        assertEquals(listOf("a"), Multiview.fill("a", emptyList(), emptyList()))
        assertEquals(listOf("a", "b"), Multiview.fill("a", listOf("b", "c"), emptyList(), max = 2))
    }

    @Test
    fun `arrows in the 2 x 2 grid`() {
        assertEquals(1, Multiview.move(GRID, 0, RIGHT))
        assertEquals(2, Multiview.move(GRID, 0, DOWN))
        assertEquals(3, Multiview.move(GRID, 2, RIGHT))
        assertEquals(1, Multiview.move(GRID, 3, UP))
        assertNull(Multiview.move(GRID, 0, LEFT))
        assertNull(Multiview.move(GRID, 0, UP))
        assertNull(Multiview.move(GRID, 3, DOWN))
        assertEquals(setOf(2, 3), Multiview.bottomRow(GRID))
    }

    @Test
    fun `arrows in one plus three`() {
        // From the big tile ▶ goes to the small tile level with its middle.
        assertEquals(2, Multiview.move(MAIN, 0, RIGHT))
        assertEquals(0, Multiview.move(MAIN, 1, LEFT))
        assertEquals(0, Multiview.move(MAIN, 3, LEFT))
        assertEquals(2, Multiview.move(MAIN, 1, DOWN))
        assertEquals(1, Multiview.move(MAIN, 2, UP))
        assertNull(Multiview.move(MAIN, 3, DOWN))
        assertEquals(setOf(0, 3), Multiview.bottomRow(MAIN))
    }

    @Test
    fun `side by side`() {
        assertEquals(1, Multiview.move(SIDE, 0, RIGHT))
        assertNull(Multiview.move(SIDE, 0, DOWN))
        assertEquals(setOf(0, 1), Multiview.bottomRow(SIDE))
    }

    @Test
    fun `small tiles decode a small variant`() {
        assertEquals(540, Multiview.maxHeight(GRID.rects[0]))
        assertEquals(360, Multiview.maxHeight(MAIN.rects[1]))
        assertEquals(1080, Multiview.maxHeight(MAIN.rects[0]))
        // A 4K screen: a quarter tile is worth 1080p.
        assertEquals(1080, Multiview.maxHeight(GRID.rects[0], 2160))
    }

    @Test
    fun `accounts over their stream limit`() {
        val limits = mapOf("x" to 2, "y" to 1, "z" to 0)
        assertEquals(mapOf("x" to (3 to 2)), Multiview.overLimit(listOf("x", "x", "m3u", "x"), limits))
        assertTrue(Multiview.overLimit(listOf("x", "y", null, "z", "z"), limits).isEmpty())
        assertEquals(listOf(0, 1, 2, 4), Multiview.withinLimits(listOf("x", "x", "m3u", "x", null), limits))
        assertEquals(listOf(0, 2), Multiview.withinLimits(listOf("y", "y", "x"), limits))
    }
}
