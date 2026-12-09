package app.shasha.core.model

import app.shasha.core.security.Redactor

/** Where a channel, title or stream comes from. */
enum class SourceKind { STREMIO_ADDON, XTREAM, M3U, XMLTV }

/** Video quality parsed from names, titles or filenames. Higher [rank] is better. */
enum class Quality(val rank: Int, val label: String) {
    UHD_4K(4, "4K"),
    FHD_1080(3, "1080p"),
    HD_720(2, "720p"),
    SD(1, "SD"),
    UNKNOWN(0, "");
}

/** Container / protocol, used to pick the Media3 media source. */
enum class StreamFormat { HLS, DASH, MPEG_TS, PROGRESSIVE, UNKNOWN;

    companion object {
        /** Guesses the format from the URL path extension (query and fragment ignored). */
        fun fromUrl(url: String): StreamFormat = when (urlExtension(url)) {
            "m3u8", "m3u" -> HLS
            "mpd" -> DASH
            "ts" -> MPEG_TS
            "mp4", "mkv", "avi", "mov", "m4v", "webm", "wmv", "flv", "mp3", "aac" -> PROGRESSIVE
            else -> UNKNOWN
        }

        /** Lowercased extension of the last path segment, or "" if none. */
        fun urlExtension(url: String): String {
            val path = url.substringBefore('#').substringBefore('?').substringBefore('|')
            val last = path.substringAfterLast('/')
            val dot = last.lastIndexOf('.')
            return if (dot < 0 || dot == last.length - 1) "" else last.substring(dot + 1).lowercase()
        }
    }
}

/**
 * How a stream can be played.
 * Only [DIRECT] plays inside the app. [P2P] (torrents) is never played — the app has no torrent engine.
 */
enum class StreamKind(val playableInApp: Boolean, val supported: Boolean) {
    DIRECT(playableInApp = true, supported = true),
    /** Opens outside the app (Stremio `externalUrl`). */
    EXTERNAL(playableInApp = false, supported = true),
    /** Stremio `infoHash` — listed but marked "Not supported". */
    P2P(playableInApp = false, supported = false),
    /** Stremio `ytId` — not supported in v1. */
    YOUTUBE(playableInApp = false, supported = false),
    /**
     * A Stremio TV channel's placeholder (core `StremioChannels`): the addon gives the real links only when asked,
     * at play time. Never played as is.
     */
    LOOKUP(playableInApp = false, supported = true),
}

/**
 * One way to play a channel, movie or episode. A merged channel or title holds several.
 *
 * [url] may embed credentials (Xtream). [toString] is redacted; never log [url] directly.
 */
data class StreamCandidate(
    val sourceId: String,
    val sourceKind: SourceKind,
    val kind: StreamKind,
    val url: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val quality: Quality = Quality.UNKNOWN,
    val format: StreamFormat = url?.let { StreamFormat.fromUrl(it) } ?: StreamFormat.UNKNOWN,
    /** Short label, e.g. the addon's stream `name` or "Xtream · Series VOD". */
    val label: String = "",
    /** Second line, e.g. the addon's stream `title`/`description`. */
    val detail: String = "",
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val bingeGroup: String? = null,
) {
    /** Stable identity for success history, independent of label changes. */
    val historyKey: String get() = "$sourceId|" + (url ?: infoHash ?: label)

    override fun toString(): String =
        "StreamCandidate(source=$sourceId/$sourceKind, kind=$kind, quality=${quality.label}, format=$format, " +
            "label=$label, url=${url?.let(Redactor::redact)}, headers=${Redactor.redactHeaders(headers)})"
}
