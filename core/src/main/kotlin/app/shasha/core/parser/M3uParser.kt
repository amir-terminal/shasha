package app.shasha.core.parser

import app.shasha.core.model.CatchupInfo
import app.shasha.core.model.Channel
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamFormat
import app.shasha.core.model.StreamKind
import app.shasha.core.model.VodItem
import app.shasha.core.model.VodType
import app.shasha.core.service.QualityParser
import okio.Buffer
import okio.BufferedSource
import java.net.URLDecoder

/** Live channel or on-demand file. */
enum class M3uKind { LIVE, VOD }

/** Header of the playlist (`#EXTM3U` line). */
data class M3uHeader(val attributes: Map<String, String>) {
    /** Guide URLs from `url-tvg` / `x-tvg-url` / `tvg-url`, comma separated, de-duplicated. */
    val epgUrls: List<String>
        get() = listOf("url-tvg", "x-tvg-url", "tvg-url")
            .mapNotNull { attributes[it] }
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
}

/** One playlist entry as written in the file. */
data class M3uEntry(
    val title: String,
    val url: String,
    /** Attribute keys are lowercased. */
    val attributes: Map<String, String>,
    val durationSecs: Double,
    /** From `#EXTVLCOPT` lines and `|Header=value` URL suffixes. */
    val headers: Map<String, String>,
    val group: String?,
    val kind: M3uKind,
) {
    val tvgId: String? get() = attributes["tvg-id"]?.takeIf { it.isNotBlank() }
    val tvgName: String? get() = attributes["tvg-name"]?.takeIf { it.isNotBlank() }
    val logo: String? get() = attributes["tvg-logo"]?.takeIf { it.isNotBlank() }
    val number: Int? get() = attributes["tvg-chno"]?.trim()?.toIntOrNull()
    val tvgShiftHours: Double? get() = attributes["tvg-shift"]?.trim()?.toDoubleOrNull()

    val catchup: CatchupInfo?
        get() {
            val mode = attributes["catchup"]?.takeIf { it.isNotBlank() }
            val days = attributes["catchup-days"]?.trim()?.toIntOrNull()
            if (mode == null && (days == null || days <= 0)) return null
            return CatchupInfo(mode ?: "default", days ?: 0, attributes["catchup-source"]?.takeIf { it.isNotBlank() })
        }

    /** Display name: the title after the comma, else `tvg-name`, else the file name. */
    val displayName: String get() = title.ifBlank { tvgName ?: url.substringBefore('?').substringAfterLast('/') }

    fun toStream(sourceId: String): StreamCandidate = StreamCandidate(
        sourceId = sourceId,
        sourceKind = SourceKind.M3U,
        kind = StreamKind.DIRECT,
        url = url,
        headers = headers,
        quality = QualityParser.parse(displayName),
        format = StreamFormat.fromUrl(url),
        label = displayName,
    )

    fun toChannel(sourceId: String): Channel = Channel(
        sourceId = sourceId,
        name = displayName,
        streams = listOf(toStream(sourceId)),
        tvgId = tvgId,
        tvgName = tvgName,
        logo = logo,
        number = number,
        group = group,
        catchup = catchup,
        tvgShiftHours = tvgShiftHours,
    )

    fun toVodItem(sourceId: String): VodItem = VodItem(
        sourceId = sourceId,
        sourceKind = SourceKind.M3U,
        id = url.hashCode().toUInt().toString(16),
        type = VodType.MOVIE,
        title = displayName,
        poster = logo,
        group = group,
        streams = listOf(toStream(sourceId)),
    )
}

/**
 * Streaming M3U/M3U8 parser. Reads line by line so 100k+ line playlists never sit in memory.
 *
 * Tolerates: UTF-8 BOM, `\r\n`, missing `#EXTM3U`, quoted/unquoted/single-quoted attributes,
 * commas inside quoted values, `#EXTGRP` as group fallback, bare URL lines without `#EXTINF`.
 *
 * @param groupOverrides user's per-group live/VOD choice; wins over the automatic classification.
 */
class M3uParser(private val groupOverrides: Map<String, M3uKind> = emptyMap()) {

    fun parse(source: BufferedSource, onHeader: (M3uHeader) -> Unit = {}, onEntry: (M3uEntry) -> Unit): Int {
        var count = 0
        var first = true
        var info: ExtInf? = null
        var extGroup: String? = null
        val vlcHeaders = LinkedHashMap<String, String>()

        while (true) {
            var line = source.readUtf8Line() ?: break
            if (first) {
                line = line.removePrefix("\uFEFF")
                first = false
            }
            line = line.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) ->
                    onHeader(M3uHeader(parseAttributes(line.substring(7)).first))

                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    info = parseExtInf(line.substring(8))
                    extGroup = null
                    vlcHeaders.clear()
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) ->
                    extGroup = line.substring(8).trim().ifEmpty { null }

                line.startsWith("#EXTVLCOPT:", ignoreCase = true) ->
                    parseVlcOpt(line.substring(11))?.let { (k, v) -> vlcHeaders[k] = v }

                line.startsWith("#") -> Unit // #KODIPROP, #EXT-X-…, comments

                // Only stream links count: an HTML login page or other text must not become channels.
                !looksLikeStreamUrl(line) -> { info = null; extGroup = null; vlcHeaders.clear() }

                else -> {
                    val (url, pipeHeaders) = splitPipeHeaders(line)
                    val attrs = info?.attributes ?: emptyMap()
                    val group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: extGroup
                    val entry = M3uEntry(
                        title = info?.title.orEmpty(),
                        url = url,
                        attributes = attrs,
                        durationSecs = info?.duration ?: -1.0,
                        headers = LinkedHashMap(vlcHeaders).apply { putAll(pipeHeaders) },
                        group = group,
                        kind = classify(url, group),
                    )
                    onEntry(entry)
                    count++
                    info = null
                    extGroup = null
                    vlcHeaders.clear()
                }
            }
        }
        return count
    }

    /** Convenience for small playlists and tests. */
    private fun looksLikeStreamUrl(line: String): Boolean {
        val i = line.indexOf("://")
        return i > 0 && line.substring(0, i).all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' } && line.none { it == '<' || it == '>' }
    }

    fun parseAll(text: String): Pair<M3uHeader?, List<M3uEntry>> {
        var header: M3uHeader? = null
        val entries = ArrayList<M3uEntry>()
        parse(Buffer().writeUtf8(text), { header = it }) { entries += it }
        return header to entries
    }

    fun classify(url: String, group: String?): M3uKind {
        group?.let { g -> groupOverrides[g]?.let { return it } }
        val ext = StreamFormat.urlExtension(url)
        if (ext in vodExtensions) return M3uKind.VOD
        if (ext in liveExtensions) return M3uKind.LIVE
        val path = url.substringBefore('?').lowercase()
        if ("/movie/" in path || "/series/" in path) return M3uKind.VOD
        if (group != null && vodGroup.containsMatchIn(group)) return M3uKind.VOD
        return M3uKind.LIVE
    }

    private data class ExtInf(val duration: Double, val attributes: Map<String, String>, val title: String)

    private fun parseExtInf(body: String): ExtInf {
        // "-1 tvg-id="x" group-title="A, B",Title"  — duration, attributes, then title after the first unquoted comma.
        var i = 0
        while (i < body.length && !body[i].isWhitespace() && body[i] != ',') i++
        val duration = body.substring(0, i).toDoubleOrNull() ?: -1.0
        val (attrs, end) = parseAttributes(body.substring(i))
        val rest = body.substring(i).substring(end)
        val title = if (rest.startsWith(",")) rest.substring(1).trim() else rest.trim()
        return ExtInf(duration, attrs, title)
    }

    /**
     * Parses `key="value" key2=value2 key3='v'` until an unquoted comma or end.
     * Returns the attributes and the index where parsing stopped (at the comma, if any).
     */
    private fun parseAttributes(s: String): Pair<Map<String, String>, Int> {
        val attrs = LinkedHashMap<String, String>()
        var i = 0
        val n = s.length
        while (i < n) {
            while (i < n && s[i].isWhitespace()) i++
            if (i >= n || s[i] == ',') break
            val keyStart = i
            while (i < n && s[i] != '=' && s[i] != ',' && !s[i].isWhitespace()) i++
            val key = s.substring(keyStart, i).lowercase()
            if (i >= n || s[i] != '=') {
                // A bare word (no '='): not an attribute; keep scanning.
                if (i < n && s[i] == ',') break
                continue
            }
            i++ // '='
            val value: String
            if (i < n && (s[i] == '"' || s[i] == '\'')) {
                val q = s[i]
                val close = s.indexOf(q, i + 1)
                if (close < 0) {
                    value = s.substring(i + 1)
                    i = n
                } else {
                    value = s.substring(i + 1, close)
                    i = close + 1
                }
            } else {
                val vStart = i
                while (i < n && !s[i].isWhitespace() && s[i] != ',') i++
                value = s.substring(vStart, i)
            }
            if (key.isNotEmpty()) attrs[key] = value.trim()
        }
        return attrs to i
    }

    private fun parseVlcOpt(opt: String): Pair<String, String>? {
        val key = opt.substringBefore('=').trim().lowercase()
        val value = opt.substringAfter('=', "").trim()
        if (value.isEmpty()) return null
        val header = vlcHeaderNames[key] ?: return null
        return header to value
    }

    private fun splitPipeHeaders(line: String): Pair<String, Map<String, String>> {
        val pipe = line.indexOf('|')
        if (pipe < 0) return line to emptyMap()
        val url = line.substring(0, pipe).trim()
        val headers = LinkedHashMap<String, String>()
        line.substring(pipe + 1).split('&').forEach { part ->
            val k = part.substringBefore('=').trim()
            val v = part.substringAfter('=', "").trim()
            if (k.isNotEmpty() && v.isNotEmpty()) {
                headers[canonicalHeader(k)] = runCatching { URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)
            }
        }
        return url to headers
    }

    private fun canonicalHeader(k: String): String = when (k.lowercase()) {
        "user-agent" -> "User-Agent"
        "referer", "referrer" -> "Referer"
        "origin" -> "Origin"
        "cookie" -> "Cookie"
        else -> k
    }

    private companion object {
        val vodExtensions = setOf("mp4", "mkv", "avi", "mov", "m4v", "webm", "wmv", "flv")
        val liveExtensions = setOf("m3u8", "ts", "mpd")
        // Only "VOD" is a safe group hint: live lists often have groups named "Movies" or "Series" (movie channels).
        val vodGroup = Regex("""(?i)(?<![a-z])vod(?![a-z])""")
        val vlcHeaderNames = mapOf(
            "http-user-agent" to "User-Agent",
            "http-referrer" to "Referer",
            "http-referer" to "Referer",
            "http-origin" to "Origin",
            "http-cookie" to "Cookie",
        )
    }
}
