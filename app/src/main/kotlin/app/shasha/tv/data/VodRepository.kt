package app.shasha.tv.data

import androidx.room.withTransaction

import android.util.Log
import androidx.sqlite.db.SimpleSQLiteQuery
import app.shasha.core.client.XtreamClient
import app.shasha.core.model.Quality
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamKind
import app.shasha.core.model.VodType
import app.shasha.core.model.XtreamEpisode
import app.shasha.core.model.XtreamSeriesInfo
import app.shasha.core.model.XtreamVodInfo
import app.shasha.core.service.KidsPolicy
import app.shasha.core.service.LibraryCategory
import app.shasha.core.service.LibraryFilter
import app.shasha.core.service.LibraryQuery
import app.shasha.core.service.LibrarySort
import app.shasha.core.service.SearchIndex
import app.shasha.core.service.QualityParser
import app.shasha.core.service.StreamRanker
import app.shasha.core.service.TitleKeys
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.db.VodEntity
import app.shasha.tv.data.db.VodGroupCount
import app.shasha.tv.platform.SettingsRepo
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * How to open a movie or series again (Details route, Continue watching, My list): its merge key plus
 * one library row and/or Stremio id to read metadata from.
 */
@Serializable
data class TitleRef(
    val type: String,
    val key: String,
    val title: String,
    val sourceId: String? = null,
    val itemId: String? = null,
    /** Stremio meta id (`tt…` or an addon's own prefix). */
    val stremioId: String? = null,
) {
    val vodType: VodType get() = runCatching { VodType.valueOf(type) }.getOrDefault(VodType.MOVIE)

    fun encode(): String = storeJson.encodeToString(this)

    companion object {
        fun decode(text: String): TitleRef? = runCatching { storeJson.decodeFromString<TitleRef>(text) }.getOrNull()

        fun of(row: VodEntity): TitleRef = TitleRef(
            row.type, row.mergeKey, row.title, row.sourceId, row.itemId,
            stremioId = row.imdbId ?: row.itemId.takeIf { row.isStremio },
        )
    }
}

/** Rows cached from a Stremio catalog have no stored streams at all (library rows store "[]" or more). */
val VodEntity.isStremio: Boolean get() = streams.isEmpty()

/** A card in a grid or row. */
data class LibraryItem(
    val ref: TitleRef,
    val title: String,
    val poster: String?,
    val backdrop: String?,
    val year: Int?,
    val genres: List<String>,
    val rating: String?,
    val quality: Int,
    val addedAt: Long?,
    val sourceId: String,
    val group: String?,
)

fun VodEntity.toItem() = LibraryItem(
    TitleRef.of(this), app.shasha.core.service.DisplayNames.title(title), poster, backdrop, year, genres.split('|').filter { it.isNotEmpty() }, rating, quality, addedAt, sourceId, groupName,
)

/** One episode, merged across sources by season and number. */
data class EpisodeInfo(
    val season: Int,
    val episode: Int,
    val title: String,
    val overview: String?,
    val thumbnail: String?,
    val released: String?,
    val durationSec: Int?,
    /** Stremio video id (`tt…:s:e`) when an addon lists it. */
    val stremioId: String?,
    /** Xtream episodes by source id. */
    val xtream: Map<String, XtreamEpisode>,
) {
    val itemSuffix: String get() = "#$season#$episode"
}

data class TitleDetails(
    val ref: TitleRef,
    val title: String,
    val year: Int?,
    val yearLabel: String?,
    val genres: List<String>,
    val plot: String?,
    val rating: String?,
    val runtimeMin: Int?,
    val poster: String?,
    val backdrop: String?,
    val imdbId: String?,
    /** Where the metadata came from (addon name or source name). */
    val metaFrom: String?,
    val trailer: String?,
    val episodes: List<EpisodeInfo>,
    /** Best quality any library row offers (from names), for the 4K / HDR chip. */
    val quality: Int,
    val kinds: Set<SourceKind>,
) {
    val seasons: List<Int> get() = episodes.map { it.season }.distinct().sorted()
}

/** A row of the Streams panel. */
data class StreamOption(val candidate: StreamCandidate, val sourceName: String, val sourceKind: SourceKind) {
    val playable: Boolean get() = candidate.kind.playableInApp && candidate.url != null
    fun toAttempt() = PlayAttempt(candidate, sourceName, sourceKind)
}

data class LibraryFacets(val genres: List<String>, val sources: List<Pair<String, String>>)

/**
 * Movies & series (milestone 7): paged library from Room, merged Details (library rows + Xtream info +
 * Stremio meta) and every stream for a movie or episode, best first. Xtream info is fetched on demand and
 * kept in memory; nothing here logs a link.
 */
@Singleton
class VodRepository @Inject constructor(
    private val db: ShashaDatabase,
    private val settings: SettingsRepo,
    private val sources: SourceRepository,
    private val stremio: StremioRepository,
    private val live: LiveRepository,
    private val http: OkHttpClient,
) {
    private val indexLock = Mutex()
    private var indexed = false

    /** Fills merge keys of rows kept from before the v5 migration (once). */
    suspend fun ensureIndexed() = indexLock.withLock {
        if (indexed) return@withLock
        if (db.library().unkeyed() > 0) {
            while (true) {
                val rows = db.library().unkeyedRows(2_000)
                if (rows.isEmpty()) break
                // One transaction per batch: 80 000 single UPDATEs would take minutes on a TV box.
                db.withTransaction { for (r in rows) {
                    val type = runCatching { VodType.valueOf(r.type) }.getOrDefault(VodType.MOVIE)
                    val year = r.year ?: TitleKeys.yearOf(r.title)
                    val streamQuality = Quality.entries.filter { r.streams.contains("\"quality\":\"${it.name}\"") }.maxOfOrNull { it.rank } ?: 0
                    val key = TitleKeys.mergeKey(type, r.imdbId, r.tmdbId, r.title, year).ifEmpty { "row:${r.rowId}" }
                    db.library().setKey(r.rowId, key, maxOf(streamQuality, QualityParser.parse(r.title).rank), year)
                } }
            }
            db.library().recomputePrimaryNow()
        }
        indexed = true
    }

    // ---- library (03-03)

    /** Applies the profile's limits and the cleanup choices to [f]. */
    suspend fun limited(f: LibraryFilter, profile: ProfileEntity?): LibraryFilter {
        val c = settings.current().cleanup
        val keep = c.keepLanguages.toList().takeIf { c.hideOtherLanguages && it.isNotEmpty() }
        val kidsGroups = if (profile?.kids == true) kidsGroups(f.type, profile) else null
        return f.copy(hideAdult = c.hideAdult || profile?.kids == true, keepLanguages = keep, onlyGroups = kidsGroups)
    }

    private suspend fun kidsGroups(type: VodType, profile: ProfileEntity): List<String> {
        val all = db.library().groupCounts(sql(LibraryQuery.groupCounts(LibraryFilter(type, hideAdult = true), System.currentTimeMillis())))
        return all.map { it.name }.filter { KidsPolicy.isKidsGroup(it) || it == profile.channelGroup }
    }

    suspend fun page(f: LibraryFilter, offset: Int, limit: Int): List<LibraryItem> {
        ensureIndexed()
        return db.library().page(sql(LibraryQuery.page(f, System.currentTimeMillis(), limit, offset))).map { it.toItem() }
    }

    /** Search (03-05): movies and series whose title words start like the query, best match first. */
    suspend fun search(q: SearchIndex.Query, profile: ProfileEntity?, limit: Int = 30): List<LibraryItem> {
        ensureIndexed()
        val pattern = SearchIndex.likePattern(q)
        val rows = VodType.entries.flatMap { type ->
            val f = limited(LibraryFilter(type, sort = LibrarySort.TITLE, search = pattern), profile)
            db.library().page(sql(LibraryQuery.page(f, System.currentTimeMillis(), SEARCH_ROWS, 0)))
        }
        return SearchIndex.rank(rows, q) { SearchIndex.key(it.title) }.take(limit).map { it.toItem() }
    }

    suspend fun count(f: LibraryFilter): Int = db.library().count(sql(LibraryQuery.count(f, System.currentTimeMillis())))

    suspend fun groups(f: LibraryFilter): List<VodGroupCount> {
        ensureIndexed()
        return db.library().groupCounts(sql(LibraryQuery.groupCounts(f, System.currentTimeMillis())))
    }

    /** Category counts for the fixed entries (All, Recently added, 4K & HDR). */
    suspend fun fixedCounts(f: LibraryFilter): Map<LibraryCategory, Int> = listOf(LibraryCategory.All, LibraryCategory.RecentlyAdded, LibraryCategory.UhdHdr)
        .associateWith { count(f.copy(category = it)) }

    /** Genre and source chips: genres sorted by how many titles have them. */
    suspend fun facets(type: VodType): LibraryFacets {
        val counts = HashMap<String, Int>()
        db.library().genreSets(type.name).forEach { set -> set.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { counts.merge(it, 1, Int::plus) } }
        val names = db.sources().all().associate { it.id to it.name }
        val srcs = db.library().sources(type.name).mapNotNull { s -> names[s.sourceId]?.let { s.sourceId to it } }
        return LibraryFacets(counts.entries.sortedByDescending { it.value }.take(40).map { it.key }, srcs)
    }

    /** Titles from the same category, for Up next's "More like this". */
    suspend fun similar(ref: TitleRef, limit: Int = 3): List<LibraryItem> {
        val row = ref.sourceId?.let { s -> ref.itemId?.let { db.library().get(s, ref.type, it) } } ?: return emptyList()
        val group = row.groupName ?: return emptyList()
        return db.library().inGroup(ref.type, group, ref.key, limit).map { it.toItem() }
    }

    suspend fun newest(type: VodType, profile: ProfileEntity?, limit: Int): List<LibraryItem> =
        page(limited(LibraryFilter(type), profile), 0, limit)

    // ---- details (03-04)

    private val vodInfos = LruMap<String, XtreamVodInfo>(30)
    private val seriesInfos = LruMap<String, XtreamSeriesInfo>(20)

    private suspend fun xtreamClient(sourceId: String): XtreamClient? {
        val row = db.sources().get(sourceId) ?: return null
        val config = row.toConfig(sources.secretsOf(sourceId)) as? SourceConfig.Xtream ?: return null
        return runCatching { XtreamClient(http, config.credentials, config.id, config.userAgent) }.getOrNull()
    }

    private suspend fun vodInfo(row: VodEntity): XtreamVodInfo? {
        val key = "${row.sourceId}/${row.itemId}"
        vodInfos[key]?.let { return it }
        val c = xtreamClient(row.sourceId) ?: return null
        val info = runCatching { withTimeoutOrNull(TIMEOUT_MS) { c.vodInfo(row.itemId.toLong()) } }
            .onFailure { Log.w(TAG, "VOD info failed: ${it.javaClass.simpleName}") }.getOrNull() ?: return null
        vodInfos[key] = info
        return info
    }

    private suspend fun seriesInfo(row: VodEntity): XtreamSeriesInfo? {
        val key = "${row.sourceId}/${row.itemId}"
        seriesInfos[key]?.let { return it }
        val c = xtreamClient(row.sourceId) ?: return null
        val info = runCatching { withTimeoutOrNull(TIMEOUT_MS) { c.seriesInfo(row.itemId.toLong()) } }
            .onFailure { Log.w(TAG, "Series info failed: ${it.javaClass.simpleName}") }.getOrNull() ?: return null
        seriesInfos[key] = info
        return info
    }

    /** Library rows that are this title, in any source (merge key, IMDb or TMDB id). */
    suspend fun members(ref: TitleRef): List<VodEntity> {
        ensureIndexed()
        val first = ref.sourceId?.let { s -> ref.itemId?.let { db.library().get(s, ref.type, it) } }
        val imdb = first?.imdbId ?: ref.stremioId?.takeIf(TitleKeys::isImdb)
        val tmdb = first?.tmdbId?.takeIf { it.isNotBlank() && it != "0" }
        return (listOfNotNull(first) + db.library().sameTitle(ref.type, ref.key, imdb, tmdb)).distinctBy { it.rowId }
    }

    suspend fun details(ref: TitleRef): TitleDetails = coroutineScope {
        val type = ref.vodType
        val rows = members(ref)
        val kinds = db.sources().all().associate { it.id to it.kind }
        val xtreamRows = rows.filter { kinds[it.sourceId] == SourceKind.XTREAM.name }.take(MAX_XTREAM_SOURCES)
        val imdb = rows.firstNotNullOfOrNull { it.imdbId } ?: ref.stremioId?.takeIf(TitleKeys::isImdb)
        val stremioId = imdb ?: ref.stremioId
        val metaJob = async { stremioId?.let { stremio.meta(type, it) } }
        val movieInfo = if (type == VodType.MOVIE) async { xtreamRows.firstOrNull()?.let { vodInfo(it) } } else null
        val seriesJobs = if (type == VodType.SERIES) xtreamRows.map { r -> async { seriesInfo(r)?.let { r.sourceId to it } } } else emptyList()
        val (metaFrom, meta) = metaJob.await() ?: (null to null)
        val vi = movieInfo?.await()
        val series = seriesJobs.awaitAll().filterNotNull()
        val si = series.firstOrNull()?.second
        val row = rows.firstOrNull()
        val p = meta?.preview

        val episodes = if (type == VodType.SERIES) mergeEpisodes(meta?.videos.orEmpty(), series) else emptyList()
        val year = meta?.year ?: row?.year ?: vi?.releaseDate?.take(4)?.toIntOrNull() ?: si?.releaseDate?.take(4)?.toIntOrNull()
        val sourceName = row?.let { r -> db.sources().get(r.sourceId)?.name }
        TitleDetails(
            ref = ref,
            title = app.shasha.core.service.DisplayNames.title(p?.name ?: row?.title ?: ref.title),
            year = year,
            yearLabel = p?.releaseInfo ?: year?.toString(),
            genres = p?.genres?.takeIf { it.isNotEmpty() }
                ?: (vi?.genre ?: si?.genre)?.split(',', '/')?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?: row?.genres?.split('|')?.filter { it.isNotEmpty() }.orEmpty(),
            plot = p?.description ?: vi?.plot ?: si?.plot ?: row?.plot,
            rating = p?.imdbRating ?: vi?.rating ?: si?.rating ?: row?.rating,
            runtimeMin = meta?.runtime?.filter { it.isDigit() }?.toIntOrNull() ?: vi?.durationSecs?.let { it / 60 },
            poster = p?.poster ?: vi?.cover ?: row?.poster,
            backdrop = p?.background ?: vi?.backdrop ?: si?.backdrop ?: rows.firstNotNullOfOrNull { it.backdrop } ?: row?.poster,
            imdbId = imdb,
            metaFrom = metaFrom ?: sourceName,
            trailer = vi?.trailer ?: si?.trailer ?: meta?.trailer,
            episodes = episodes,
            quality = rows.maxOfOrNull { it.quality } ?: 0,
            kinds = rows.mapNotNull { r -> kinds[r.sourceId]?.let { runCatching { SourceKind.valueOf(it) }.getOrNull() } }.toSet() +
                (if (meta != null) setOf(SourceKind.STREMIO_ADDON) else emptySet()),
        )
    }

    private fun mergeEpisodes(videos: List<app.shasha.core.model.StremioVideo>, series: List<Pair<String, XtreamSeriesInfo>>): List<EpisodeInfo> {
        val map = LinkedHashMap<Pair<Int, Int>, EpisodeInfo>()
        for (v in videos) {
            val s = v.season ?: continue
            val e = v.episode ?: continue
            map[s to e] = EpisodeInfo(s, e, v.title, v.overview, v.thumbnail, v.released?.take(10), null, v.id, emptyMap())
        }
        for ((sourceId, info) in series) for ((season, list) in info.episodes) for (ep in list) {
            val k = season to ep.episode
            val old = map[k]
            map[k] = old?.copy(
                xtream = old.xtream + (sourceId to ep),
                durationSec = old.durationSec ?: ep.durationSecs,
                overview = old.overview ?: ep.plot,
                thumbnail = old.thumbnail ?: ep.image,
            ) ?: EpisodeInfo(season, ep.episode, ep.title, ep.plot, ep.image, null, ep.durationSecs, null, mapOf(sourceId to ep))
        }
        return map.values.sortedWith(compareBy({ if (it.season == 0) Int.MAX_VALUE else it.season }, { it.episode }))
    }

    // ---- streams

    /**
     * Every stream for a movie, or for [episode] of a series, from all sources: library rows (Xtream, M3U),
     * Xtream episodes and Stremio addons. Ranked by quality, addon/source order and past results;
     * P2P and YouTube are kept (last) so the panel can show them as not supported.
     */
    suspend fun streams(ref: TitleRef, details: TitleDetails?, episode: EpisodeInfo?): List<StreamOption> = coroutineScope {
        val configs = sources.configs().associateBy { it.id }
        val names = db.sources().all().associate { it.id to it.name }
        val type = ref.vodType
        val stremioJob = async {
            val id = if (type == VodType.SERIES) episode?.stremioId ?: details?.imdbId?.let { i -> episode?.let { TitleKeys.stremioEpisodeId(i, it.season, it.episode) } }
            else details?.imdbId ?: ref.stremioId
            id?.let { stremio.streams(type, it) }.orEmpty()
        }
        val local = if (type == VodType.MOVIE) {
            members(ref).flatMap { r ->
                val c = configs[r.sourceId] ?: return@flatMap emptyList()
                withAgent(c, StreamSealer.decode(r.streams, c.id, c.kind, c.secrets))
            }
        } else {
            episode?.xtream.orEmpty().mapNotNull { (sourceId, ep) ->
                val c = configs[sourceId] as? SourceConfig.Xtream ?: return@mapNotNull null
                runCatching { XtreamClient(http, c.credentials, c.id, c.userAgent).episodeStream(ep) }.getOrNull()
                    ?.let { s -> s.copy(label = names[sourceId] ?: s.label, quality = maxOf(s.quality, QualityParser.parse(ep.title)) { a, b -> a.rank - b.rank }) }
            }
        }
        val all = (local + stremioJob.await()).distinctBy { it.historyKey }
        val order = db.sources().all().sortedWith(compareBy({ it.kind != SourceKind.STREMIO_ADDON.name }, { it.position }, { it.addedAtMs })).map { it.id }
        StreamRanker(order, live.history(all)).rank(all).map { s ->
            val kind = configs[s.sourceId]?.kind ?: s.sourceKind
            StreamOption(s, configs[s.sourceId]?.name ?: names[s.sourceId] ?: s.label, kind)
        }
    }

    private fun withAgent(c: SourceConfig, list: List<StreamCandidate>): List<StreamCandidate> {
        val agent = (c as? SourceConfig.M3u)?.userAgent ?: (c as? SourceConfig.Xtream)?.userAgent
        return list.map { s ->
            if (agent.isNullOrBlank() || s.headers.keys.any { it.equals("User-Agent", true) }) s else s.copy(headers = s.headers + ("User-Agent" to agent))
        }
    }

    /** "N streams found" on Discover: counts without ranking. */
    suspend fun streamCount(ref: TitleRef): Int {
        val id = ref.stremioId ?: return members(ref).size
        val local = members(ref).count { !it.isStremio && it.streams != "[]" }
        return local + stremio.streams(ref.vodType, id).count { it.kind != StreamKind.EXTERNAL }
    }

    private fun sql(q: app.shasha.core.service.Sql) = SimpleSQLiteQuery(q.sql, q.args.toTypedArray())

    private companion object {
        const val TAG = "VodRepository"
        const val TIMEOUT_MS = 15_000L
        const val MAX_XTREAM_SOURCES = 3
        const val SEARCH_ROWS = 200
    }
}

/** A tiny thread-safe LRU for fetched info. */
class LruMap<K, V>(private val max: Int) {
    private val map = object : LinkedHashMap<K, V>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?) = size > max
    }

    operator fun get(key: K): V? = synchronized(map) { map[key] }
    operator fun set(key: K, value: V) { synchronized(map) { map[key] = value } }
}
