package app.shasha.core.service

/** What a profile says it watches most ("What do you watch most?"), in the order picked. */
enum class Interest {
    SPORTS, MOVIES, SERIES, NEWS, LIVE_TV, DOCUMENTARIES;

    companion object {
        const val MAX = 3

        /** "SPORTS,MOVIES" → [SPORTS, MOVIES]; unknown names are skipped, at most [MAX]. */
        fun decode(text: String?): List<Interest> =
            text.orEmpty().split(',').mapNotNull { n -> entries.firstOrNull { it.name == n.trim() } }.distinct().take(MAX)

        fun encode(list: List<Interest>): String = list.distinct().take(MAX).joinToString(",") { it.name }

        /** OK on a tile: unpicked → next number (if fewer than [MAX]); picked → removed, the rest move up. */
        fun toggle(list: List<Interest>, i: Interest): List<Interest> = when {
            i in list -> list - i
            list.size >= MAX -> list
            else -> list + i
        }

        /** Moves [i] [by] places (−1 earlier, +1 later), clamped. */
        fun move(list: List<Interest>, i: Interest, by: Int): List<Interest> {
            val from = list.indexOf(i)
            if (from < 0) return list
            val to = (from + by).coerceIn(0, list.lastIndex)
            return list.toMutableList().apply { removeAt(from); add(to, i) }
        }
    }
}

/** A Home chapter: a self-contained block of rows. */
enum class HomeChapter { CONTINUE, SPORTS, NEWS, LIVE, MOVIES, SERIES, DOCUMENTARIES, POPULAR, ADDONS, KIDS }

/** What the hero shows. */
enum class HeroKind { GAME, NEWS_CHANNEL, TITLE }

data class HomeContext(
    val interests: List<Interest>,
    val kids: Boolean = false,
    /** The profile follows at least one team. */
    val followsTeams: Boolean = false,
    /** A followed team is playing now (or kicks off within 30 minutes). */
    val followedLive: Boolean = false,
    /** Local hour, 0–23. */
    val hour: Int = 20,
    /** Light time-of-day nudge; only applies when more than one interest is picked. */
    val timeOfDay: Boolean = true,
)

/**
 * Orders Home's chapters for a profile. The order is stable for a profile (people find rows by how many
 * presses down they are); only live events and a light time-of-day nudge move things:
 * - Kids profiles: Continue watching, then the Kids chapter only.
 * - Continue watching is always 1st or 2nd.
 * - A time-sensitive first pick (Sports, News, Live TV) goes above Continue watching; Movies, Series and
 *   Documentaries go below it.
 * - A followed live game puts Sports first, for profiles that follow a team.
 * - Sports appears for profiles that picked it or follow a team; News and Documentaries only when picked.
 */
object HomeOrderer {
    private val timeSensitive = setOf(HomeChapter.SPORTS, HomeChapter.NEWS, HomeChapter.LIVE)

    /** Picked interests, or a general default when none were picked. */
    fun picks(c: HomeContext): List<Interest> {
        val base = c.interests.ifEmpty { listOf(Interest.MOVIES, Interest.SERIES, Interest.LIVE_TV) }
        if (!c.timeOfDay || base.size < 2 || Interest.NEWS !in base) return base
        val morning = c.hour in 5..10
        val night = c.hour >= 21 || c.hour <= 2
        return when {
            morning -> listOf(Interest.NEWS) + (base - Interest.NEWS)
            night && base.first() == Interest.NEWS -> (base - Interest.NEWS) + Interest.NEWS
            else -> base
        }
    }

    fun chapters(c: HomeContext): List<HomeChapter> {
        if (c.kids) return listOf(HomeChapter.CONTINUE, HomeChapter.KIDS)
        val picked = picks(c).map(::chapterOf).toMutableList()
        if (c.followsTeams && c.followedLive) { picked.remove(HomeChapter.SPORTS); picked.add(0, HomeChapter.SPORTS) }
        val out = mutableListOf<HomeChapter>()
        val first = picked.first()
        if (first in timeSensitive) out += first
        out += HomeChapter.CONTINUE
        out += picked
        if (c.followsTeams) out += HomeChapter.SPORTS
        out += listOf(HomeChapter.LIVE, HomeChapter.MOVIES, HomeChapter.SERIES, HomeChapter.POPULAR, HomeChapter.ADDONS)
        return out.distinct()
    }

    /** The hero follows the first chapter that has something to lead with. */
    fun hero(chapters: List<HomeChapter>, hasGame: Boolean, hasNews: Boolean): HeroKind {
        for (ch in chapters) {
            when (ch) {
                HomeChapter.SPORTS -> if (hasGame) return HeroKind.GAME
                HomeChapter.NEWS -> if (hasNews) return HeroKind.NEWS_CHANNEL
                HomeChapter.CONTINUE, HomeChapter.LIVE -> Unit
                else -> return HeroKind.TITLE
            }
        }
        return HeroKind.TITLE
    }

    fun chapterOf(i: Interest): HomeChapter = when (i) {
        Interest.SPORTS -> HomeChapter.SPORTS
        Interest.MOVIES -> HomeChapter.MOVIES
        Interest.SERIES -> HomeChapter.SERIES
        Interest.NEWS -> HomeChapter.NEWS
        Interest.LIVE_TV -> HomeChapter.LIVE
        Interest.DOCUMENTARIES -> HomeChapter.DOCUMENTARIES
    }
}

/** What a live channel mostly shows, guessed from its group and name. */
enum class ChannelGenre { NEWS, SPORTS, DOCUMENTARY }

object ChannelGenres {
    private val news = listOf("news", "اخبار", "أخبار", "nachrichten", "noticias", "actualites", "notizie", "haber", "nieuws")
    private val sports = listOf("sport", "رياض", "deporte", "football", "soccer", "futbol", "calcio")
    private val docs = listOf("documentar", "docu", "doku", "وثائقي", "nature", "history", "science")

    /** The group decides first; the channel name is a fallback ("News 24" in an ungrouped list). */
    fun of(group: String?, name: String): ChannelGenre? = match(group) ?: match(name)

    private fun match(text: String?): ChannelGenre? {
        if (text.isNullOrBlank()) return null
        val t = NameNormalizer.fold(text)
        return when {
            sports.any { NameNormalizer.fold(it) in t } -> ChannelGenre.SPORTS
            news.any { NameNormalizer.fold(it) in t } -> ChannelGenre.NEWS
            docs.any { NameNormalizer.fold(it) in t } -> ChannelGenre.DOCUMENTARY
            else -> null
        }
    }
}
