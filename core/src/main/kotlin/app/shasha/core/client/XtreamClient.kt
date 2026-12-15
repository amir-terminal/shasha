package app.shasha.core.client

import app.shasha.core.service.TitleKeys

import app.shasha.core.model.CatchupInfo
import app.shasha.core.model.Channel
import app.shasha.core.model.Programme
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamKind
import app.shasha.core.model.VodItem
import app.shasha.core.model.VodType
import app.shasha.core.model.XtreamAccount
import app.shasha.core.model.XtreamCategory
import app.shasha.core.model.XtreamCredentials
import app.shasha.core.model.XtreamEpisode
import app.shasha.core.model.XtreamLiveStream
import app.shasha.core.model.XtreamSeries
import app.shasha.core.model.XtreamSeriesInfo
import app.shasha.core.model.XtreamVodInfo
import app.shasha.core.model.XtreamVodStream
import app.shasha.core.parser.XmltvTime
import app.shasha.core.parser.XtreamJson
import app.shasha.core.service.QualityParser
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeToSequence
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Response
import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8

/** Live stream container. HLS is preferred; some channels play better as MPEG-TS. */
enum class LiveFormat(val extension: String) { HLS("m3u8"), MPEG_TS("ts") }

/**
 * Xtream Codes `player_api.php` client (VERIFY per provider — not a formal standard).
 *
 * Every URL this class builds contains the username and password. They are never put in exception
 * messages or [toString]; use [app.shasha.core.security.Redactor] with [XtreamCredentials.secrets] before logging.
 */
class XtreamClient(
    private val http: OkHttpClient,
    private val credentials: XtreamCredentials,
    private val sourceId: String,
    private val userAgent: String? = null,
) {
    private val base: HttpUrl = credentials.server.toHttpUrlOrNull()
        ?: throw SourceException.Malformed("Server address is not a valid URL")

    private val headers: Map<String, String> = userAgent?.let { mapOf("User-Agent" to it) } ?: emptyMap()

    // ---- API ---------------------------------------------------------------------------------

    /** Account status. Throws [SourceException.AuthFailed] when the panel rejects the login. */
    suspend fun account(): XtreamAccount {
        val account = http.getAndRead(apiUrl(null), headers, credentials.secrets) { XtreamJson.account(XtreamJson.parse(it.body.string())) }
        if (!account.authenticated) throw SourceException.AuthFailed("The server rejected this username or password")
        return account
    }

    suspend fun liveCategories(): List<XtreamCategory> = list("get_live_categories", XtreamJson::category)
    suspend fun vodCategories(): List<XtreamCategory> = list("get_vod_categories", XtreamJson::category)
    suspend fun seriesCategories(): List<XtreamCategory> = list("get_series_categories", XtreamJson::category)

    suspend fun liveStreams(categoryId: String? = null): List<XtreamLiveStream> =
        list("get_live_streams", XtreamJson::liveStream, categoryId?.let { mapOf("category_id" to it) } ?: emptyMap())

    /** Streams items one by one for very large panels (sync into Room without holding the list). */
    suspend fun liveStreams(categoryId: String? = null, onItem: (XtreamLiveStream) -> Unit): Int =
        each("get_live_streams", XtreamJson::liveStream, categoryId?.let { mapOf("category_id" to it) } ?: emptyMap(), onItem)

    suspend fun vodStreams(categoryId: String? = null): List<XtreamVodStream> =
        list("get_vod_streams", XtreamJson::vodStream, categoryId?.let { mapOf("category_id" to it) } ?: emptyMap())

    suspend fun series(categoryId: String? = null): List<XtreamSeries> =
        list("get_series", XtreamJson::series, categoryId?.let { mapOf("category_id" to it) } ?: emptyMap())

    suspend fun vodInfo(vodId: Long): XtreamVodInfo =
        http.getAndRead(apiUrl("get_vod_info", mapOf("vod_id" to vodId.toString())), headers, credentials.secrets) {
            XtreamJson.vodInfo(XtreamJson.parse(it.body.string()), vodId)
        }

    suspend fun seriesInfo(seriesId: Long): XtreamSeriesInfo =
        http.getAndRead(apiUrl("get_series_info", mapOf("series_id" to seriesId.toString())), headers, credentials.secrets) {
            XtreamJson.seriesInfo(XtreamJson.parse(it.body.string()))
        }

    /** Now/next. Titles and descriptions arrive base64-encoded and are decoded. */
    suspend fun shortEpg(streamId: Long, limit: Int = 4): List<Programme> =
        http.getAndRead(
            apiUrl("get_short_epg", mapOf("stream_id" to streamId.toString(), "limit" to limit.toString())),
            headers, credentials.secrets,
        ) { XtreamJson.epgListings(XtreamJson.parse(it.body.string()), streamId.toString()) }

    /** Full EPG for one channel, including archive flags. */
    suspend fun fullEpg(streamId: Long): List<Programme> =
        http.getAndRead(apiUrl("get_simple_data_table", mapOf("stream_id" to streamId.toString())), headers, credentials.secrets) {
            XtreamJson.epgListings(XtreamJson.parse(it.body.string()), streamId.toString())
        }

    // ---- URLs (contain credentials) ------------------------------------------------------------

    fun xmltvUrl(): String = base.newBuilder().addPathSegment("xmltv.php")
        .addQueryParameter("username", credentials.username)
        .addQueryParameter("password", credentials.password)
        .build().toString()

    fun liveUrl(streamId: Long, format: LiveFormat = LiveFormat.HLS): String = mediaUrl("live", "$streamId.${format.extension}")

    fun movieUrl(streamId: Long, containerExtension: String): String = mediaUrl("movie", "$streamId.$containerExtension")

    fun episodeUrl(episodeId: Long, containerExtension: String): String = mediaUrl("series", "$episodeId.$containerExtension")

    /**
     * Catch-up: `{server}/timeshift/{u}/{p}/{duration_min}/{YYYY-MM-DD:HH-MM}/{stream_id}.ts` — **VERIFY**.
     * The start time is written in the server's local time; pass its UTC offset in minutes.
     */
    fun catchupUrl(streamId: Long, startMs: Long, durationMinutes: Int, serverUtcOffsetMinutes: Int = 0): String {
        val local = startMs / 1000 + serverUtcOffsetMinutes * 60L
        val days = Math.floorDiv(local, 86_400L)
        val secOfDay = Math.floorMod(local, 86_400L)
        val (y, m, d) = XmltvTime.civilFromDays(days)
        val stamp = "%04d-%02d-%02d:%02d-%02d".format(y, m, d, secOfDay / 3600, (secOfDay % 3600) / 60)
        return base.newBuilder()
            .addPathSegment("timeshift").addPathSegment(credentials.username).addPathSegment(credentials.password)
            .addPathSegment(durationMinutes.toString()).addPathSegment(stamp).addPathSegment("$streamId.ts")
            .build().toString()
    }

    // ---- Model mapping -------------------------------------------------------------------------

    fun toChannel(stream: XtreamLiveStream, categoryNames: Map<String, String>, format: LiveFormat = LiveFormat.HLS): Channel {
        val url = liveUrl(stream.streamId, format)
        return Channel(
            sourceId = sourceId,
            name = stream.name,
            streams = listOf(candidate(url, stream.name)),
            tvgId = stream.epgChannelId,
            logo = stream.icon,
            number = stream.number,
            group = stream.categoryId?.let { categoryNames[it] },
            catchup = if (stream.tvArchive && stream.tvArchiveDays > 0) CatchupInfo("xtream", stream.tvArchiveDays) else null,
        )
    }

    fun toVodItem(vod: XtreamVodStream, categoryNames: Map<String, String>): VodItem = VodItem(
        sourceId = sourceId,
        sourceKind = SourceKind.XTREAM,
        id = vod.streamId.toString(),
        type = VodType.MOVIE,
        title = vod.name,
        year = TitleKeys.yearOf(vod.name),
        poster = vod.icon,
        rating = vod.rating,
        tmdbId = vod.tmdbId,
        group = vod.categoryId?.let { categoryNames[it] },
        streams = listOf(candidate(movieUrl(vod.streamId, vod.containerExtension), vod.name)),
        addedAtMs = vod.addedSec?.takeIf { it > 0 }?.times(1000),
    )

    fun toVodItem(series: XtreamSeries, categoryNames: Map<String, String>): VodItem = VodItem(
        sourceId = sourceId,
        sourceKind = SourceKind.XTREAM,
        id = series.seriesId.toString(),
        type = VodType.SERIES,
        title = series.name,
        year = series.releaseDate?.take(4)?.toIntOrNull() ?: TitleKeys.yearOf(series.name),
        poster = series.cover,
        backdrop = series.backdrop,
        genres = series.genre?.split(',', '/')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
        plot = series.plot,
        rating = series.rating,
        tmdbId = series.tmdbId,
        group = series.categoryId?.let { categoryNames[it] },
        addedAtMs = series.lastModifiedSec?.takeIf { it > 0 }?.times(1000),
    )

    fun episodeStream(episode: XtreamEpisode): StreamCandidate =
        candidate(episodeUrl(episode.id, episode.containerExtension), episode.title)

    private fun candidate(url: String, name: String) = StreamCandidate(
        sourceId = sourceId,
        sourceKind = SourceKind.XTREAM,
        kind = StreamKind.DIRECT,
        url = url,
        headers = headers,
        quality = QualityParser.parse(name),
        label = name,
    )

    override fun toString(): String = "XtreamClient(source=$sourceId, $credentials)"

    // ---- Internals -----------------------------------------------------------------------------

    private fun apiUrl(action: String?, params: Map<String, String> = emptyMap()): String {
        val b = base.newBuilder().addPathSegment("player_api.php")
            .addQueryParameter("username", credentials.username)
            .addQueryParameter("password", credentials.password)
        action?.let { b.addQueryParameter("action", it) }
        params.forEach { (k, v) -> b.addQueryParameter(k, v) }
        return b.build().toString()
    }

    private fun mediaUrl(kind: String, file: String): String = base.newBuilder()
        .addPathSegment(kind).addPathSegment(credentials.username).addPathSegment(credentials.password).addPathSegment(file)
        .build().toString()

    private suspend fun <T : Any> list(action: String, map: (JsonObject) -> T?, params: Map<String, String> = emptyMap()): List<T> {
        val out = ArrayList<T>()
        each(action, map, params) { out += it }
        return out
    }

    private suspend fun <T : Any> each(
        action: String,
        map: (JsonObject) -> T?,
        params: Map<String, String>,
        onItem: (T) -> Unit,
    ): Int = http.getAndRead(apiUrl(action, params), headers, credentials.secrets) { readArray(it, map, onItem) }

    /**
     * Streams a top-level JSON array element by element. Panels sometimes answer with an object
     * (keyed by id), `{}` / `null` / empty body for "nothing", or a `user_info` block when the login fails.
     */
    @OptIn(ExperimentalSerializationApi::class)
    private fun <T : Any> readArray(response: Response, map: (JsonObject) -> T?, onItem: (T) -> Unit): Int {
        val source = response.body.source()
        if (source.rangeEquals(0, UTF8_BOM)) source.skip(UTF8_BOM.size.toLong())
        var count = 0
        when (firstNonWhitespace(source)) {
            '[' -> XtreamJson.json
                .decodeToSequence(source.inputStream(), JsonElement.serializer(), DecodeSequenceMode.ARRAY_WRAPPED)
                .forEach { el -> (el as? JsonObject)?.let(map)?.let { onItem(it); count++ } }
            '{' -> {
                val obj = XtreamJson.parse(source.readUtf8()) as JsonObject
                if (obj.containsKey("user_info")) {
                    if (!XtreamJson.account(obj).authenticated) throw SourceException.AuthFailed("The server rejected this username or password")
                    return 0
                }
                obj.values.forEach { el -> (el as? JsonObject)?.let(map)?.let { onItem(it); count++ } }
            }
            else -> Unit
        }
        return count
    }

    private fun firstNonWhitespace(source: BufferedSource): Char? {
        val peek = source.peek()
        while (!peek.exhausted()) {
            val c = (peek.readByte().toInt() and 0xFF).toChar()
            if (!c.isWhitespace()) return c
        }
        return null
    }

    private companion object {
        val UTF8_BOM = "\uFEFF".encodeUtf8()
    }
}
