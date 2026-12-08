package app.shasha.core.multiview

/** A tile's place on the 1920×1080 design canvas, as fractions of the screen (0..1). */
data class TileRect(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val bottom get() = y + h
    val centerX get() = x + w / 2
    val centerY get() = y + h / 2
}

/** Multiview layouts (05-06): 2 × 2, one big and three small, two side by side. */
enum class MultiviewLayout(val tiles: Int) {
    GRID(4), MAIN(4), SIDE(2);

    /** The tiles' places, from the board (8 px gaps on 1920 × 1080). */
    val rects: List<TileRect>
        get() = when (this) {
            GRID -> listOf(px(0, 0, 956, 536), px(964, 0, 956, 536), px(0, 544, 956, 536), px(964, 544, 956, 536))
            MAIN -> listOf(px(0, 0, 1400, 1080), px(1408, 0, 512, 355), px(1408, 363, 512, 354), px(1408, 725, 512, 355))
            SIDE -> listOf(px(0, 270, 956, 538), px(964, 270, 956, 538))
        }

    private companion object {
        fun px(x: Int, y: Int, w: Int, h: Int) = TileRect(x / 1920f, y / 1080f, w / 1920f, h / 1080f)
    }
}

enum class Direction { LEFT, RIGHT, UP, DOWN }

/**
 * Multiview rules that don't need Android: which channels fill the tiles, how the arrows move between
 * tiles, which tiles touch the bottom (▼ goes to the control bar from there), the largest video worth
 * decoding for a tile, and which accounts a set of tiles would take over their stream limit.
 */
object Multiview {
    const val MAX_TILES = 4

    /**
     * The first channels: the one playing, then channels showing live followed games, then favourites,
     * without repeats, at most [MAX_TILES]. Fewer when there is nothing more to show (the rest stay empty).
     */
    fun fill(current: String?, liveGames: List<String>, favourites: List<String>, max: Int = MAX_TILES): List<String> =
        (listOfNotNull(current) + liveGames + favourites).distinct().take(max)

    /**
     * The tile an arrow moves to from [from] in [layout]: the nearest tile on that side, preferring one that
     * overlaps the current tile across the move (so ▶ from the big 1+3 tile lands on the small tile beside
     * it at the same height). Null at the edge. Directions are on screen: the caller swaps ◀▶ in RTL.
     */
    fun move(layout: MultiviewLayout, from: Int, d: Direction): Int? {
        val rects = layout.rects
        val a = rects.getOrNull(from) ?: return null
        val eps = 0.001f
        val candidates = rects.withIndex().filter { (i, b) ->
            i != from && when (d) {
                Direction.LEFT -> b.right <= a.x + eps
                Direction.RIGHT -> b.x >= a.right - eps
                Direction.UP -> b.bottom <= a.y + eps
                Direction.DOWN -> b.y >= a.bottom - eps
            }
        }
        if (candidates.isEmpty()) return null
        fun overlap(b: TileRect) = when (d) {
            Direction.LEFT, Direction.RIGHT -> minOf(a.bottom, b.bottom) - maxOf(a.y, b.y)
            Direction.UP, Direction.DOWN -> minOf(a.right, b.right) - maxOf(a.x, b.x)
        }
        fun gap(b: TileRect) = when (d) {
            Direction.LEFT -> a.x - b.right
            Direction.RIGHT -> b.x - a.right
            Direction.UP -> a.y - b.bottom
            Direction.DOWN -> b.y - a.bottom
        }
        fun across(b: TileRect) = when (d) {
            Direction.LEFT, Direction.RIGHT -> kotlin.math.abs(b.centerY - a.centerY)
            Direction.UP, Direction.DOWN -> kotlin.math.abs(b.centerX - a.centerX)
        }
        val overlapping = candidates.filter { overlap(it.value) > eps }
        val pool = overlapping.ifEmpty { candidates }
        return pool.minWith(compareBy<IndexedValue<TileRect>> { gap(it.value) }.thenBy { across(it.value) }.thenBy { it.index }).index
    }

    /** Tiles with nothing below them: ▼ there goes to the control bar. */
    fun bottomRow(layout: MultiviewLayout): Set<Int> =
        layout.rects.indices.filter { move(layout, it, Direction.DOWN) == null }.toSet()

    /**
     * The largest video height worth decoding in a tile of [rect] on a screen [screenHeightPx] tall: the
     * tile's own height rounded up to a usual rung, so small tiles take a low-bitrate variant.
     */
    fun maxHeight(rect: TileRect, screenHeightPx: Int = 1080): Int {
        val h = rect.h * screenHeightPx
        return RUNGS.firstOrNull { it >= h * 0.9f } ?: RUNGS.last()
    }

    private val RUNGS = listOf(360, 480, 540, 720, 1080)

    /**
     * Accounts the tiles would take over their limit. [tileSources] = each tile's source id (null: empty or
     * unknown), [limits] = streams allowed per source (only accounts that say, i.e. Xtream). Returns
     * source id → (tiles using it, allowed).
     */
    fun overLimit(tileSources: List<String?>, limits: Map<String, Int>): Map<String, Pair<Int, Int>> =
        tileSources.filterNotNull().groupingBy { it }.eachCount()
            .mapNotNull { (id, n) -> limits[id]?.takeIf { it in 1 until n }?.let { id to (n to it) } }
            .toMap()

    /**
     * "Use N tiles": keeps tiles in order but drops the ones past each account's limit. Indexes of the tiles
     * to keep.
     */
    fun withinLimits(tileSources: List<String?>, limits: Map<String, Int>): List<Int> {
        val used = HashMap<String, Int>()
        return tileSources.indices.filter { i ->
            val id = tileSources[i] ?: return@filter true
            val max = limits[id]?.takeIf { it > 0 } ?: return@filter true
            val n = (used[id] ?: 0) + 1
            used[id] = n
            n <= max
        }
    }
}
