package app.shasha.core.service

import app.shasha.core.sports.SportKind

/** 10.5 Edit Home: when a row shows. */
enum class RowShow {
    /** Every time (a sport with nothing on today shows its empty state). */
    ALWAYS,
    /** Only while it has something: a sport with a game today, a chapter with items. */
    WHEN_ON,
    /** Only while one of its games is live. */
    DURING_EVENT,
    HIDDEN;

    /** The next mode on OK. Chapters only switch between Always and Hidden: they have no events. */
    fun next(sport: Boolean): RowShow = if (sport) entries[(ordinal + 1) % entries.size] else if (this == HIDDEN) ALWAYS else HIDDEN
}

/** One Home row: a chapter, or one sport's row (the Sports chapter is a row per sport). */
sealed interface HomeRowId {
    val key: String
    data class Chapter(val chapter: HomeChapter) : HomeRowId { override val key get() = "c:" + chapter.name }
    data class Sport(val sport: SportKind) : HomeRowId { override val key get() = "s:" + sport.name }

    companion object {
        fun parse(key: String): HomeRowId? = when {
            key.startsWith("c:") -> runCatching { Chapter(HomeChapter.valueOf(key.drop(2))) }.getOrNull()
            key.startsWith("s:") -> runCatching { Sport(SportKind.valueOf(key.drop(2))) }.getOrNull()
            else -> null
        }
    }
}

data class HomeRowPref(val id: HomeRowId, val show: RowShow)

/**
 * A profile's Edit Home choices: row order and modes, and the hero switches. An empty [rows] means "as Home
 * orders it"; rows Home gains later (a newly followed sport) slot in where Home would put them.
 */
data class HomeLayout(
    val rows: List<HomeRowPref> = emptyList(),
    /** The hero changes to the biggest event for you, in its own style. */
    val autoBigNights: Boolean = true,
    /** A 2-second light sweep the first time the app opens on a big night. */
    val eventIntro: Boolean = true,
    /** Focus and buttons take your team's colours on matchday. */
    val teamColours: Boolean = true,
    /** Scores of games you'll watch later stay hidden until you watch. */
    val hideScores: Boolean = false,
) {
    /** One line for storage: flags, then `key=MODE` per row. */
    fun encode(): String = buildString {
        append("v1;")
        append(listOf(autoBigNights, eventIntro, teamColours, hideScores).joinToString("") { if (it) "1" else "0" })
        rows.forEach { append(';').append(it.id.key).append('=').append(it.show.name) }
    }

    companion object {
        fun decode(text: String?): HomeLayout {
            val parts = text?.split(';') ?: return HomeLayout()
            if (parts.size < 2 || parts[0] != "v1" || parts[1].length != 4) return HomeLayout()
            val f = parts[1].map { it == '1' }
            val rows = parts.drop(2).mapNotNull { p ->
                val (k, m) = p.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
                val id = HomeRowId.parse(k) ?: return@mapNotNull null
                val show = runCatching { RowShow.valueOf(m) }.getOrNull() ?: return@mapNotNull null
                HomeRowPref(id, show)
            }.distinctBy { it.id }
            return HomeLayout(rows, f[0], f[1], f[2], f[3])
        }
    }
}

/** What Home has for a row right now, so its mode can decide. */
data class RowState(val hasContent: Boolean, val live: Boolean = false)

object HomeLayouts {
    /**
     * Home's own order with the Sports chapter opened into one row per sport ([sports], main sport first):
     * the main sport always shows, other sports when something's on, chapters always.
     */
    fun defaults(chapters: List<HomeChapter>, sports: List<SportKind>): List<HomeRowPref> = chapters.flatMap { c ->
        if (c == HomeChapter.SPORTS) sports.mapIndexed { i, s -> HomeRowPref(HomeRowId.Sport(s), if (i == 0) RowShow.ALWAYS else RowShow.WHEN_ON) }
        else listOf(HomeRowPref(HomeRowId.Chapter(c), RowShow.ALWAYS))
    }

    /**
     * The saved order over Home's: saved rows Home still has, in their order and mode; a row Home gained since
     * goes right after the row it follows in Home's order (or first). Saved rows Home no longer has are dropped.
     */
    fun merge(saved: List<HomeRowPref>, defaults: List<HomeRowPref>): List<HomeRowPref> {
        if (saved.isEmpty()) return defaults
        val known = defaults.mapTo(HashSet()) { it.id }
        val out = saved.filter { it.id in known }.toMutableList()
        defaults.forEachIndexed { i, d ->
            if (out.any { it.id == d.id }) return@forEachIndexed
            val before = defaults.subList(0, i).lastOrNull { p -> out.any { it.id == p.id } }
            val at = if (before == null) 0 else out.indexOfFirst { it.id == before.id } + 1
            out.add(at, d)
        }
        return out
    }

    /** Whether a row shows. A chapter with nothing in it never shows, whatever its mode. */
    fun visible(p: HomeRowPref, s: RowState): Boolean = when (p.show) {
        RowShow.HIDDEN -> false
        RowShow.ALWAYS -> p.id is HomeRowId.Sport || s.hasContent
        RowShow.WHEN_ON -> s.hasContent
        RowShow.DURING_EVENT -> s.live
    }

    /** [rows] with the row at [index] moved by [delta] (−1 up, +1 down), clamped to the list. */
    fun move(rows: List<HomeRowPref>, index: Int, delta: Int): List<HomeRowPref> {
        val to = (index + delta).coerceIn(0, rows.lastIndex)
        if (index !in rows.indices || to == index) return rows
        return rows.toMutableList().apply { add(to, removeAt(index)) }
    }
}
