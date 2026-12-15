package app.shasha.core.client

import app.shasha.core.service.Trailers

import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamKind
import app.shasha.core.model.StremioAddon
import app.shasha.core.model.StremioCatalog
import app.shasha.core.model.StremioCatalogExtra
import app.shasha.core.model.StremioManifest
import app.shasha.core.model.StremioMeta
import app.shasha.core.model.StremioMetaPreview
import app.shasha.core.model.StremioResource
import app.shasha.core.model.StremioSubtitle
import app.shasha.core.model.StremioVideo
import app.shasha.core.parser.arr
import app.shasha.core.parser.asString
import app.shasha.core.parser.bool
import app.shasha.core.parser.int
import app.shasha.core.parser.obj
import app.shasha.core.parser.objects
import app.shasha.core.parser.str
import app.shasha.core.parser.strings
import app.shasha.core.service.QualityParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient

/**
 * Stremio addon protocol client (manifest, catalog, meta, stream, subtitles).
 * It only calls an addon for resources it declares ([StremioAddon.supports]) and returns empty
 * results otherwise. P2P (`infoHash`) streams are listed but never playable.
 */
class StremioAddonClient(private val http: OkHttpClient) {

    suspend fun fetchManifest(url: String): StremioAddon {
        val manifestUrl = normalizeManifestUrl(url)
        val manifest = http.getAndRead(manifestUrl) { parseManifest(it.body.string()) }
        return StremioAddon(manifestUrl, baseUrl(manifestUrl), manifest)
    }

    suspend fun catalog(addon: StremioAddon, type: String, catalogId: String, extra: Map<String, String> = emptyMap()): List<StremioMetaPreview> {
        if (!addon.supports("catalog", type, catalogId)) return emptyList()
        return http.getAndRead(resourceUrl(addon, "catalog", type, catalogId, extra)) { r ->
            parseObject(r.body.string()).arr("metas")?.objects()?.mapNotNull(::parsePreview) ?: emptyList()
        }
    }

    suspend fun meta(addon: StremioAddon, type: String, id: String): StremioMeta? {
        if (!addon.supports("meta", type, id)) return null
        return http.getAndRead(resourceUrl(addon, "meta", type, id)) { r -> parseObject(r.body.string()).obj("meta")?.let(::parseMeta) }
    }

    /** Streams for a movie id (`tt…`) or an episode id (`tt…:season:episode`), mapped to candidates in addon order. */
    suspend fun streams(addon: StremioAddon, type: String, id: String): List<StreamCandidate> {
        if (!addon.supports("stream", type, id)) return emptyList()
        return http.getAndRead(resourceUrl(addon, "stream", type, id)) { r ->
            parseObject(r.body.string()).arr("streams")?.objects()?.mapNotNull { toCandidate(addon, it) } ?: emptyList()
        }
    }

    suspend fun subtitles(addon: StremioAddon, type: String, id: String, extra: Map<String, String> = emptyMap()): List<StremioSubtitle> {
        if (!addon.supports("subtitles", type, id)) return emptyList()
        return http.getAndRead(resourceUrl(addon, "subtitles", type, id, extra)) { r ->
            parseObject(r.body.string()).arr("subtitles")?.objects()?.mapNotNull { s ->
                val url = s.str("url") ?: return@mapNotNull null
                StremioSubtitle(id = s.str("id") ?: url, url = url, lang = s.str("lang") ?: "und")
            } ?: emptyList()
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** `stremio://host/manifest.json` → `https://host/manifest.json`; adds `/manifest.json` when missing. */
        fun normalizeManifestUrl(raw: String): String {
            var s = raw.trim()
            if (s.startsWith("stremio://", ignoreCase = true)) s = "https://" + s.substring("stremio://".length)
            if (!s.contains("://")) s = "https://$s"
            val path = s.substringBefore('?')
            if (!path.endsWith("/manifest.json")) {
                val query = s.substringAfter('?', "")
                s = path.trimEnd('/') + "/manifest.json" + if (query.isNotEmpty()) "?$query" else ""
            }
            return s
        }

        /** Manifest URL without `/manifest.json` (and without any query). */
        fun baseUrl(manifestUrl: String): String = manifestUrl.substringBefore('?').removeSuffix("/manifest.json")

        /** `{base}/{resource}/{type}/{id}.json` or `{base}/{resource}/{type}/{id}/{extra}.json`. */
        fun resourceUrl(addon: StremioAddon, resource: String, type: String, id: String, extra: Map<String, String> = emptyMap()): String {
            val sb = StringBuilder(addon.baseUrl).append('/').append(resource).append('/')
                .append(encodeComponent(type)).append('/').append(encodeComponent(id))
            if (extra.isNotEmpty()) {
                sb.append('/').append(extra.entries.joinToString("&") { (k, v) -> encodeComponent(k) + "=" + encodeComponent(v) })
            }
            return sb.append(".json").toString()
        }

        /** JavaScript `encodeURIComponent`, which is what Stremio clients use. */
        fun encodeComponent(value: String): String {
            val sb = StringBuilder()
            for (b in value.toByteArray(Charsets.UTF_8)) {
                val c = (b.toInt() and 0xFF)
                val ch = c.toChar()
                if (c < 0x80 && (ch.isLetterOrDigit() || ch in "-_.!~*'()")) sb.append(ch)
                else sb.append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 0xF])
            }
            return sb.toString()
        }

        fun parseManifest(text: String): StremioManifest {
            val o = parseObject(text)
            val types = o.strings("types")
            val resources = (o["resources"] as? JsonArray)?.mapNotNull { r ->
                when (r) {
                    is JsonPrimitive -> r.asString()?.let { StremioResource(it, null, null) }
                    is JsonObject -> r.str("name")?.let { name ->
                        StremioResource(name, (r["types"] as? JsonArray)?.let { r.strings("types") }, (r["idPrefixes"] as? JsonArray)?.let { r.strings("idPrefixes") })
                    }
                    else -> null
                }
            } ?: emptyList()
            val catalogs = o.arr("catalogs")?.objects()?.mapNotNull { c ->
                val type = c.str("type") ?: return@mapNotNull null
                val id = c.str("id") ?: return@mapNotNull null
                val extras = c.arr("extra")?.objects()?.mapNotNull { e ->
                    e.str("name")?.let { StremioCatalogExtra(it, e.bool("isRequired") ?: false, e.strings("options")) }
                } ?: emptyList()
                // Older manifests: extraSupported / extraRequired string arrays.
                val legacy = c.strings("extraSupported").filter { n -> extras.none { it.name == n } }.map { n ->
                    StremioCatalogExtra(n, n in c.strings("extraRequired"), emptyList())
                }
                StremioCatalog(type, id, c.str("name") ?: id, extras + legacy)
            } ?: emptyList()
            val id = o.str("id") ?: throw SourceException.Malformed("Addon manifest has no id")
            return StremioManifest(
                id = id,
                version = o.str("version") ?: "0.0.0",
                name = o.str("name") ?: id,
                description = o.str("description"),
                logo = o.str("logo"),
                types = types,
                resources = resources,
                catalogs = catalogs,
                idPrefixes = (o["idPrefixes"] as? JsonArray)?.let { o.strings("idPrefixes") },
                configurationRequired = o.obj("behaviorHints")?.bool("configurationRequired") ?: false,
            )
        }

        fun parsePreview(o: JsonObject): StremioMetaPreview? {
            val id = o.str("id") ?: return null
            return StremioMetaPreview(
                id = id,
                type = o.str("type") ?: "movie",
                name = o.str("name") ?: id,
                poster = o.str("poster"),
                posterShape = o.str("posterShape"),
                background = o.str("background"),
                logo = o.str("logo"),
                description = o.str("description"),
                releaseInfo = o.str("releaseInfo"),
                imdbRating = o.str("imdbRating"),
                genres = o.strings("genres").ifEmpty { o.strings("genre") },
            )
        }

        fun parseMeta(o: JsonObject): StremioMeta? {
            val preview = parsePreview(o) ?: return null
            val videos = o.arr("videos")?.objects()?.mapNotNull { v ->
                val vid = v.str("id") ?: return@mapNotNull null
                StremioVideo(
                    id = vid,
                    title = v.str("title") ?: v.str("name") ?: vid,
                    season = v.int("season"),
                    episode = v.int("episode") ?: v.int("number"),
                    released = v.str("released"),
                    thumbnail = v.str("thumbnail"),
                    overview = v.str("overview") ?: v.str("description"),
                )
            } ?: emptyList()
            return StremioMeta(
                preview = preview,
                runtime = o.str("runtime"),
                year = o.str("year")?.take(4)?.toIntOrNull() ?: preview.releaseInfo?.take(4)?.toIntOrNull(),
                cast = o.strings("cast"),
                director = o.strings("director"),
                videos = videos.sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 })),
                trailer = o.arr("trailers")?.objects()?.firstNotNullOfOrNull { t -> t.str("source")?.takeIf { t.str("type") != "Clip" } }
                    ?.let(Trailers::youTubeId)
                    ?: o.arr("trailerStreams")?.objects()?.firstNotNullOfOrNull { it.str("ytId") }?.let(Trailers::youTubeId),
            )
        }

        /**
         * Maps a stream object: `url` → play in app (with `proxyHeaders.request`), `externalUrl` → opens outside,
         * `infoHash` → P2P, not supported, `ytId` → not supported in v1.
         */
        fun toCandidate(addon: StremioAddon, s: JsonObject): StreamCandidate? {
            val hints = s.obj("behaviorHints")
            val headers = hints?.obj("proxyHeaders")?.obj("request")
                ?.mapNotNull { (k, v) -> v.asString()?.let { k to it } }?.toMap() ?: emptyMap()
            val name = s.str("name") ?: addon.manifest.name
            val detail = s.str("title") ?: s.str("description") ?: ""
            val filename = hints?.str("filename")
            val url = s.str("url")
            val external = s.str("externalUrl")
            val infoHash = s.str("infoHash")
            val ytId = s.str("ytId")
            val kind = when {
                url != null -> StreamKind.DIRECT
                infoHash != null -> StreamKind.P2P
                ytId != null -> StreamKind.YOUTUBE
                external != null -> StreamKind.EXTERNAL
                else -> return null
            }
            return StreamCandidate(
                sourceId = addon.manifest.id,
                sourceKind = SourceKind.STREMIO_ADDON,
                kind = kind,
                url = url ?: external.takeIf { kind == StreamKind.EXTERNAL },
                headers = if (kind == StreamKind.DIRECT) headers else emptyMap(),
                quality = QualityParser.parse(name, detail, filename),
                label = name,
                detail = detail,
                infoHash = infoHash,
                fileIdx = s.int("fileIdx"),
                bingeGroup = hints?.str("bingeGroup"),
            )
        }

        private fun parseObject(text: String): JsonObject =
            json.parseToJsonElement(text) as? JsonObject ?: throw SourceException.Malformed("Expected a JSON object")
    }
}
