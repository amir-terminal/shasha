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

/** A Home chapter: a group of rows. Home shows them as one strip, without headings between them. */
enum class HomeChapter { CONTINUE, SPORTS, LIVE, MOVIES, SERIES, POPULAR, ADDONS, KIDS }

/** What the hero shows. */
enum class HeroKind { GAME, TITLE }

/**
 * The two kinds of Home a profile can have. Its first interest decides: Sport leads with tonight's game,
 * anything else with films and series. The other half is never hidden, only lower down.
 */
enum class HomeLead {
    MOVIES, SPORTS;

    /** The interest stored for this lead (profiles keep a list of interests; only the first matters now). */
    val interest: Interest get() = if (this == SPORTS) Interest.SPORTS else Interest.MOVIES

    companion object {
        fun of(interests: List<Interest>): HomeLead = if (interests.firstOrNull() == Interest.SPORTS) SPORTS else MOVIES
    }
}

data class HomeContext(
    val interests: List<Interest>,
    val kids: Boolean = false,
    /** The profile follows at least one team. */
    val followsTeams: Boolean = false,
    /** A followed team is playing now (or kicks off within 30 minutes). */
    val followedLive: Boolean = false,
)

/**
 * Orders Home's chapters for a profile. The order is stable (people find rows by how many presses down
 * they are); only a followed live game moves things:
 * - Kids profiles: Continue watching, then the Kids chapter only.
 * - Movies: Continue watching, films, series, most watched channels, then games.
 * - Sport: games, Continue watching, most watched channels, then films and series.
 * - A followed team playing now puts games first on a Movies Home too.
 */
object HomeOrderer {
    fun chapters(c: HomeContext): List<HomeChapter> {
        if (c.kids) return listOf(HomeChapter.CONTINUE, HomeChapter.KIDS)
        val out = when (HomeLead.of(c.interests)) {
            HomeLead.SPORTS -> listOf(HomeChapter.SPORTS, HomeChapter.CONTINUE, HomeChapter.LIVE, HomeChapter.MOVIES, HomeChapter.SERIES)
            HomeLead.MOVIES -> listOf(HomeChapter.CONTINUE, HomeChapter.MOVIES, HomeChapter.SERIES, HomeChapter.LIVE, HomeChapter.SPORTS)
        }.toMutableList()
        if (c.followsTeams && c.followedLive) { out.remove(HomeChapter.SPORTS); out.add(0, HomeChapter.SPORTS) }
        return out + listOf(HomeChapter.POPULAR, HomeChapter.ADDONS)
    }

    /** A game leads only when games come first and there is one to show; otherwise a title. */
    fun hero(chapters: List<HomeChapter>, hasGame: Boolean): HeroKind =
        if (chapters.firstOrNull() == HomeChapter.SPORTS && hasGame) HeroKind.GAME else HeroKind.TITLE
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
