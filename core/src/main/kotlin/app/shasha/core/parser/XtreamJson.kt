package app.shasha.core.parser

import app.shasha.core.service.Trailers

import app.shasha.core.model.Programme
import app.shasha.core.model.XtreamAccount
import app.shasha.core.model.XtreamCategory
import app.shasha.core.model.XtreamEpisode
import app.shasha.core.model.XtreamLiveStream
import app.shasha.core.model.XtreamSeries
import app.shasha.core.model.XtreamSeriesInfo
import app.shasha.core.model.XtreamVodInfo
import app.shasha.core.model.XtreamVodStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okio.ByteString.Companion.decodeBase64

/**
 * Maps Xtream Codes JSON to models. Not a formal standard (VERIFY per provider), so every field is
 * read leniently and missing/odd values fall back instead of failing the whole sync.
 */
object XtreamJson {
    val json: Json = Json { ignoreUnknownKeys = true }

    /** Parses a response body. Anything that isn't a JSON object or array (e.g. an HTML error page) is rejected. */
    fun parse(text: String): JsonElement {
        val element = json.parseToJsonElement(text)
        require(element is JsonObject || element is JsonArray) { "Expected a JSON object or array" }
        return element
    }

    /** Root of `player_api.php` without an action. */
    fun account(root: JsonElement): XtreamAccount {
        val o = root as? JsonObject ?: JsonObject(emptyMap())
        val user = o.obj("user_info") ?: JsonObject(emptyMap())
        val server = o.obj("server_info")
        return XtreamAccount(
            authenticated = user.bool("auth") ?: user.isNotEmpty(),
            status = user.str("status"),
            expiresAtSec = user.long("exp_date")?.takeIf { it > 0 },
            activeConnections = user.int("active_cons"),
            maxConnections = user.int("max_connections"),
            isTrial = user.bool("is_trial") ?: false,
            createdAtSec = user.long("created_at"),
            allowedFormats = user.strings("allowed_output_formats"),
            serverTimezone = server?.str("timezone"),
        )
    }

    fun category(o: JsonObject): XtreamCategory? {
        val id = o.str("category_id") ?: return null
        return XtreamCategory(id, o.str("category_name") ?: id, o.str("parent_id")?.takeIf { it != "0" })
    }

    fun liveStream(o: JsonObject): XtreamLiveStream? {
        val id = o.long("stream_id") ?: return null
        return XtreamLiveStream(
            streamId = id,
            name = o.str("name") ?: "#$id",
            number = o.int("num"),
            icon = o.str("stream_icon"),
            epgChannelId = o.str("epg_channel_id"),
            categoryId = o.str("category_id"),
            tvArchive = o.bool("tv_archive") ?: false,
            tvArchiveDays = o.int("tv_archive_duration") ?: 0,
        )
    }

    fun vodStream(o: JsonObject): XtreamVodStream? {
        val id = o.long("stream_id") ?: return null
        return XtreamVodStream(
            streamId = id,
            name = o.str("name") ?: "#$id",
            icon = o.str("stream_icon"),
            categoryId = o.str("category_id"),
            rating = o.str("rating"),
            containerExtension = o.str("container_extension") ?: "mp4",
            addedSec = o.long("added"),
            tmdbId = o.str("tmdb") ?: o.str("tmdb_id"),
        )
    }

    fun series(o: JsonObject): XtreamSeries? {
        val id = o.long("series_id") ?: return null
        return XtreamSeries(
            seriesId = id,
            name = o.str("name") ?: "#$id",
            cover = o.str("cover"),
            categoryId = o.str("category_id"),
            plot = o.str("plot"),
            genre = o.str("genre"),
            releaseDate = o.str("releaseDate") ?: o.str("release_date"),
            rating = o.str("rating"),
            backdrop = firstString(o["backdrop_path"]),
            tmdbId = o.str("tmdb") ?: o.str("tmdb_id"),
            lastModifiedSec = o.long("last_modified"),
        )
    }

    /** `get_vod_info`: `{ info: {...}, movie_data: {...} }`; `info` may be `[]` when the panel has nothing. */
    fun vodInfo(root: JsonElement, fallbackId: Long): XtreamVodInfo {
        val o = root as? JsonObject ?: JsonObject(emptyMap())
        val info = o.obj("info") ?: JsonObject(emptyMap())
        val data = o.obj("movie_data") ?: JsonObject(emptyMap())
        return XtreamVodInfo(
            streamId = data.long("stream_id") ?: fallbackId,
            name = data.str("name") ?: info.str("name") ?: "#$fallbackId",
            plot = info.str("plot") ?: info.str("description"),
            genre = info.str("genre"),
            releaseDate = info.str("releasedate") ?: info.str("release_date"),
            durationSecs = duration(info),
            cover = info.str("movie_image") ?: info.str("cover_big"),
            backdrop = firstString(info["backdrop_path"]),
            rating = info.str("rating"),
            tmdbId = info.str("tmdb_id"),
            containerExtension = data.str("container_extension") ?: "mp4",
            trailer = Trailers.youTubeId(info.str("youtube_trailer")),
        )
    }

    /** `get_series_info`: episodes is usually `{ "1": [...], "2": [...] }`, sometimes a flat array. */
    fun seriesInfo(root: JsonElement): XtreamSeriesInfo {
        val o = root as? JsonObject ?: JsonObject(emptyMap())
        val info = o.obj("info") ?: JsonObject(emptyMap())
        val raw = ArrayList<XtreamEpisode>()
        when (val eps = o["episodes"]) {
            is JsonObject -> eps.forEach { (seasonKey, list) ->
                (list as? JsonArray)?.objects()?.forEach { e -> episode(e, seasonKey.toIntOrNull())?.let { raw += it } }
            }
            is JsonArray -> eps.forEach { item ->
                when (item) {
                    is JsonObject -> episode(item, null)?.let { raw += it }
                    is JsonArray -> item.objects().forEach { e -> episode(e, null)?.let { raw += it } }
                    else -> Unit
                }
            }
            else -> Unit
        }
        val bySeason = raw.groupBy { it.season }.toSortedMap()
            .mapValues { (_, list) -> list.sortedBy { it.episode } }
        return XtreamSeriesInfo(
            name = info.str("name") ?: "",
            plot = info.str("plot"),
            cover = info.str("cover"),
            backdrop = firstString(info["backdrop_path"]),
            genre = info.str("genre"),
            releaseDate = info.str("releaseDate") ?: info.str("release_date"),
            rating = info.str("rating"),
            tmdbId = info.str("tmdb") ?: info.str("tmdb_id"),
            episodes = LinkedHashMap(bySeason),
            trailer = Trailers.youTubeId(info.str("youtube_trailer")),
        )
    }

    private fun episode(o: JsonObject, seasonFromKey: Int?): XtreamEpisode? {
        val id = o.long("id") ?: return null
        val info = o.obj("info") ?: JsonObject(emptyMap())
        val season = o.int("season") ?: seasonFromKey ?: 1
        val num = o.int("episode_num") ?: 0
        return XtreamEpisode(
            id = id,
            season = season,
            episode = num,
            title = o.str("title") ?: "S$season E$num",
            containerExtension = o.str("container_extension") ?: "mp4",
            durationSecs = duration(info),
            plot = info.str("plot"),
            image = info.str("movie_image"),
        )
    }

    /**
     * `get_short_epg` / `get_simple_data_table`: `{ epg_listings: [...] }` with base64 title and description.
     * Uses the unix `start_timestamp`/`stop_timestamp` fields (the formatted ones are in server local time).
     */
    fun epgListings(root: JsonElement, channelId: String): List<Programme> {
        val list = (root as? JsonObject)?.arr("epg_listings") ?: (root as? JsonArray) ?: return emptyList()
        return list.objects().mapNotNull { e ->
            val start = e.long("start_timestamp") ?: return@mapNotNull null
            val stop = e.long("stop_timestamp") ?: e.long("end_timestamp") ?: return@mapNotNull null
            Programme(
                channelId = channelId,
                startMs = start * 1000,
                stopMs = stop * 1000,
                title = decodeBase64Text(e.str("title")) ?: "",
                description = decodeBase64Text(e.str("description")),
                language = e.str("lang"),
                hasArchive = e.bool("has_archive"),
            )
        }
    }

    /** Base64 → UTF-8. Returns the input unchanged when it isn't valid base64 or valid text. */
    fun decodeBase64Text(value: String?): String? {
        if (value == null) return null
        val bytes = value.decodeBase64() ?: return value
        val text = bytes.utf8()
        return if ('\uFFFD' in text || text.any { it < ' ' && it != '\n' && it != '\r' && it != '\t' }) value else text.trim()
    }

    /**
     * Length in seconds. `duration` ("01:52:30") wins over `duration_secs`, which some panels fill with minutes.
     */
    private fun duration(info: JsonObject): Int? = hms(info.str("duration")) ?: info.int("duration_secs")?.takeIf { it > 0 }

    internal fun hms(text: String?): Int? {
        val parts = text?.trim()?.split(':')?.takeIf { it.size in 2..3 } ?: return null
        val n = parts.map { it.toIntOrNull() ?: return null }
        val secs = if (n.size == 3) n[0] * 3600 + n[1] * 60 + n[2] else n[0] * 60 + n[1]
        return secs.takeIf { it > 0 }
    }

    private fun firstString(e: JsonElement?): String? = when (e) {
        is JsonArray -> e.firstNotNullOfOrNull { it.asString() }
        else -> e.asString()
    }
}
