package app.shasha.core.service

import app.shasha.core.model.Quality
import app.shasha.core.model.StremioCatalog
import app.shasha.core.model.StremioMetaPreview
import app.shasha.core.model.VodType

/** Keys that join the same movie or series across Xtream, M3U and Stremio (DATA_SOURCES › Merging). */
object TitleKeys {
    private val imdb = Regex("""^tt\d{5,}$""")
    private val yearPatterns = listOf(
        Regex("""[(\[]\s*((?:19|20)\d{2})\s*[)\]]"""),
        Regex("""[-–|:]\s*((?:19|20)\d{2})\s*$"""),
        Regex("""\s((?:19|20)\d{2})\s*$"""),
    )

    fun isImdb(id: String?): Boolean = id != null && imdb.matches(id)

    /** IMDb id, else TMDB id (per type: movie and TV ids overlap), else folded title + year. */
    fun mergeKey(type: VodType, imdbId: String?, tmdbId: String?, title: String, year: Int?): String {
        imdbId?.trim()?.lowercase()?.takeIf(::isImdb)?.let { return "imdb:$it" }
        tmdbId?.trim()?.takeIf { it.isNotEmpty() && it != "0" }?.let { return "tmdb:${type.name.lowercase()}:$it" }
        return "t:${type.name.lowercase()}:${titleKey(title)}:${year ?: yearOf(title) ?: ""}"
    }

    /** Folded title without year, country prefix, quality tags or brackets. */
    fun titleKey(title: String): String {
        var t = title
        for (p in yearPatterns) t = p.replace(t, " ")
        return NameNormalizer.channelKey(t)
    }

    /** Year written in a title: "Name (2021)", "Name - 2021", "Name 2021". */
    fun yearOf(title: String): Int? = yearPatterns.firstNotNullOfOrNull { it.find(title.trim())?.groupValues?.get(1)?.toIntOrNull() }

    /** Stremio video id for an episode: `tt123:1:2`. */
    fun stremioEpisodeId(metaId: String, season: Int, episode: Int): String = "$metaId:$season:$episode"
}

enum class LibrarySort { RECENTLY_ADDED, TITLE, YEAR, RATING }

enum class QualityFilter(val minRank: Int) { ANY(0), UHD(Quality.UHD_4K.rank), FHD(Quality.FHD_1080.rank), HD(Quality.HD_720.rank) }

/** Year chip: a decade, or older than the oldest decade. */
enum class YearFilter(val from: Int?, val to: Int?) {
    ANY(null, null), Y2020S(2020, 2029), Y2010S(2010, 2019), Y2000S(2000, 2009), Y1990S(1990, 1999), OLDER(null, 1989)
}

/** The category list on 03-03. */
sealed interface LibraryCategory {
    data object All : LibraryCategory
    data object RecentlyAdded : LibraryCategory
    data object UhdHdr : LibraryCategory
    data class Group(val name: String) : LibraryCategory
}

data class LibraryFilter(
    val type: VodType,
    val category: LibraryCategory = LibraryCategory.All,
    val sourceId: String? = null,
    val genre: String? = null,
    val year: YearFilter = YearFilter.ANY,
    val quality: QualityFilter = QualityFilter.ANY,
    val sort: LibrarySort = LibrarySort.RECENTLY_ADDED,
    /** Profile and cleanup limits. */
    val hideAdult: Boolean = true,
    /** Kept languages when "other languages" are hidden; unknown language always stays. */
    val keepLanguages: List<String>? = null,
    /** Kids profiles: only these groups. */
    val onlyGroups: List<String>? = null,
    /** Search (03-05): core SearchIndex.likePattern over the `searchKey` column. */
    val search: String? = null,
)

/** A query for Room's @RawQuery: SQL with `?` and its arguments in order. */
data class Sql(val sql: String, val args: List<Any>)

/**
 * Movies & series (03-03) as SQL over the `vod` table, so 80 000 titles are paged, never loaded.
 * Columns: staged, isPrimary, type, sourceId, groupName, genres ('|' separated), year, quality (rank),
 * addedAt (ms), title, rating, adult, language.
 */
object LibraryQuery {
    /** "NEW" badge and the "Recently added" category: added in the last 14 days. */
    const val NEW_DAYS = 14
    const val DAY_MS = 86_400_000L

    fun where(f: LibraryFilter, nowMs: Long): Sql {
        val parts = mutableListOf("staged = 0", "isPrimary = 1", "type = ?")
        val args = mutableListOf<Any>(f.type.name)
        when (val c = f.category) {
            LibraryCategory.All -> Unit
            LibraryCategory.RecentlyAdded -> { parts += "addedAt >= ?"; args += nowMs - NEW_DAYS * DAY_MS }
            LibraryCategory.UhdHdr -> { parts += "quality >= ?"; args += Quality.UHD_4K.rank }
            is LibraryCategory.Group -> { parts += "groupName = ?"; args += c.name }
        }
        f.sourceId?.let { parts += "sourceId = ?"; args += it }
        f.search?.let { parts += "(' ' || searchKey) LIKE ? ESCAPE '${SearchIndex.LIKE_ESCAPE}'"; args += it }
        f.genre?.let { parts += "('|' || genres || '|') LIKE ?"; args += "%|$it|%" }
        f.year.from?.let { parts += "year >= ?"; args += it }
        f.year.to?.let { parts += "year <= ?"; args += it }
        if (f.quality != QualityFilter.ANY) { parts += "quality >= ?"; args += f.quality.minRank }
        if (f.hideAdult) parts += "adult = 0"
        f.keepLanguages?.takeIf { it.isNotEmpty() }?.let { keep ->
            parts += "(language IS NULL OR language IN (${keep.joinToString { "?" }}))"; args.addAll(keep)
        }
        f.onlyGroups?.let { groups ->
            if (groups.isEmpty()) parts += "0" else { parts += "groupName IN (${groups.joinToString { "?" }})"; args.addAll(groups) }
        }
        return Sql(parts.joinToString(" AND "), args)
    }

    fun orderBy(sort: LibrarySort): String = when (sort) {
        LibrarySort.RECENTLY_ADDED -> "addedAt IS NULL, addedAt DESC, rowId DESC"
        LibrarySort.TITLE -> "title COLLATE NOCASE, rowId"
        LibrarySort.YEAR -> "year IS NULL, year DESC, title COLLATE NOCASE"
        LibrarySort.RATING -> "CAST(rating AS REAL) DESC, title COLLATE NOCASE"
    }

    fun page(f: LibraryFilter, nowMs: Long, limit: Int, offset: Int): Sql {
        val w = where(f, nowMs)
        return Sql("SELECT * FROM vod WHERE ${w.sql} ORDER BY ${orderBy(f.sort)} LIMIT ? OFFSET ?", w.args + limit + offset)
    }

    fun count(f: LibraryFilter, nowMs: Long): Sql {
        val w = where(f, nowMs)
        return Sql("SELECT COUNT(*) FROM vod WHERE ${w.sql}", w.args)
    }

    /** Category counts: everything but the category itself narrows them. */
    fun groupCounts(f: LibraryFilter, nowMs: Long): Sql {
        val w = where(f.copy(category = LibraryCategory.All), nowMs)
        return Sql("SELECT groupName AS name, COUNT(*) AS count FROM vod WHERE ${w.sql} AND groupName IS NOT NULL GROUP BY groupName ORDER BY MIN(rowId)", w.args)
    }

    /** Card badge: "4K" beats "NEW". */
    fun badge(qualityRank: Int, addedAtMs: Long?, nowMs: Long): String? = when {
        qualityRank >= Quality.UHD_4K.rank -> Quality.UHD_4K.label
        addedAtMs != null && addedAtMs >= nowMs - NEW_DAYS * DAY_MS -> "NEW"
        else -> null
    }
}

/** Stremio catalogs on Discover: which ones show, the extras to send, and paging with `skip`. */
object CatalogPaging {
    /** Titles kept per catalog in Room for offline and instant Discover. */
    const val CACHE_LIMIT = 100

    /** Shown on Discover when nothing but `genre`/`skip` is required (search catalogs need a query). */
    fun discoverable(catalog: StremioCatalog): Boolean = (catalog.requiredExtras() - setOf("skip")).isEmpty()

    /** Used by Search: the catalog takes `search` and needs nothing Search can't send. */
    fun searchable(catalog: StremioCatalog): Boolean =
        catalog.supportsExtra("search") && (catalog.requiredExtras() - setOf("search", "skip")).isEmpty()

    fun searchExtra(text: String): Map<String, String> = mapOf("search" to text.trim())

    fun extra(catalog: StremioCatalog, skip: Int, genre: String? = null): Map<String, String> = buildMap {
        if (genre != null && catalog.supportsExtra("genre")) put("genre", genre)
        if (skip > 0 && catalog.supportsExtra("skip")) put("skip", skip.toString())
    }

    /** The `skip` for the next page, or null when the catalog can't page or the last page was empty. */
    fun nextSkip(catalog: StremioCatalog, loaded: Int, lastPageSize: Int): Int? =
        if (!catalog.supportsExtra("skip") || lastPageSize == 0) null else loaded

    /** Adds a page, dropping titles already listed (addons often repeat the last items). */
    fun append(existing: List<StremioMetaPreview>, page: List<StremioMetaPreview>): List<StremioMetaPreview> {
        val seen = existing.mapTo(HashSet()) { it.id }
        return existing + page.filter { seen.add(it.id) }
    }
}

/** Trailer links: YouTube ids from Xtream `youtube_trailer` or Stremio `trailers`, which may be full links. */
object Trailers {
    private val id = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val inLink = Regex("""(?:v=|youtu\.be/|embed/|shorts/)([A-Za-z0-9_-]{11})""")

    fun youTubeId(raw: String?): String? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (id.matches(s)) return s
        return inLink.find(s)?.groupValues?.get(1)
    }
}
