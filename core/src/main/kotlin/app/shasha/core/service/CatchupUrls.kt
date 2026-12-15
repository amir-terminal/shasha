package app.shasha.core.service

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * Builds the link that replays a past programme from a channel's live link (DATA_SOURCES › Catch-up).
 *
 * The result contains whatever the live link contains (Xtream logins included): never log it.
 *
 * Supported modes:
 * - `xtream` / `xc`: `{server}/timeshift/{u}/{p}/{duration_min}/{YYYY-MM-DD:HH-MM}/{stream_id}.ts` — **VERIFY**.
 *   The time is written in the server's time zone (`server_info.timezone`), UTC when unknown.
 * - `default`: `catchup-source` is the whole link, with placeholders.
 * - `append`: `catchup-source` is added to the live link.
 * - `shift`: `utc` and `lutc` query parameters are added to the live link.
 * - `flussonic` / `fs`: Flussonic archive paths built from the live link.
 *
 * Placeholders: `{utc}` `{start}` `${start}` `{timestamp}` (start, Unix seconds), `{utcend}` `{end}`
 * `${end}` (stop), `{lutc}` `{now}` `${now}` (now), `{duration}` `${duration}` (seconds), `{duration:N}`
 * (seconds ÷ N), `{offset}` `${offset}` (seconds from start to now), `{offset:N}`, `{Y} {m} {d} {H} {M} {S}`
 * (start in UTC), and `{utc:FORMAT}` / `{start:FORMAT}` / `{end:FORMAT}` / `${start:FORMAT}` where FORMAT
 * uses the letters Y m d H M S.
 */
object CatchupUrls {
    data class Request(val startMs: Long, val stopMs: Long, val nowMs: Long) {
        val durationSec: Long get() = ((stopMs - startMs) / 1000).coerceAtLeast(60)
        val durationMin: Long get() = (durationSec + 59) / 60
    }

    /** Modes this app can replay; others are listed as not supported. */
    val SUPPORTED = setOf("xtream", "xc", "default", "append", "shift", "flussonic", "flussonic-hls", "flussonic-ts", "fs")

    fun supports(mode: String?, source: String?): Boolean {
        val m = mode?.lowercase() ?: return false
        if (m !in SUPPORTED) return false
        return m != "default" || !source.isNullOrBlank()
    }

    /**
     * @param mode the channel's catch-up mode ("xtream" for Xtream sources).
     * @param liveUrl the channel's live link (opened, not sealed).
     * @param source the `catchup-source` template (opened).
     * @param serverZone Xtream server time zone id, e.g. "Europe/London".
     * @return the replay link, or null when this mode or link can't be replayed.
     */
    fun build(mode: String?, liveUrl: String, source: String?, request: Request, serverZone: String? = null): String? =
        when (mode?.lowercase()) {
            "xtream", "xc" -> xtream(liveUrl, request, serverZone)
            "default" -> source?.takeIf { it.isNotBlank() }?.let { fill(it, request) }
            "append" -> source?.takeIf { it.isNotBlank() }?.let { liveUrl + fill(it, request) }
                ?: shift(liveUrl, request)
            "shift" -> shift(liveUrl, request)
            "flussonic", "flussonic-hls", "flussonic-ts", "fs" -> flussonic(liveUrl, request)
            else -> null
        }

    private val xtreamLive = Regex("""^(https?://[^/]+(?:/[^/]+)*?)/(?:live/)?([^/]+)/([^/]+)/(\d+)(?:\.[A-Za-z0-9]+)?(\?.*)?$""")

    /** Xtream / `xc`: the live link `{server}/live/{u}/{p}/{id}.{ext}` (or without `live/`). */
    fun xtream(liveUrl: String, request: Request, serverZone: String?): String? {
        val m = xtreamLive.matchEntire(liveUrl) ?: return null
        val (base, user, pass, id) = m.destructured
        val zone = serverZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneOffset.UTC
        val t = ZonedDateTime.ofInstant(Instant.ofEpochMilli(request.startMs), zone)
        val stamp = "%04d-%02d-%02d:%02d-%02d".format(t.year, t.monthValue, t.dayOfMonth, t.hour, t.minute)
        return "$base/timeshift/$user/$pass/${request.durationMin}/$stamp/$id.ts"
    }

    private fun shift(liveUrl: String, request: Request): String {
        val sep = if ('?' in liveUrl) '&' else '?'
        return "$liveUrl${sep}utc=${request.startMs / 1000}&lutc=${request.nowMs / 1000}"
    }

    private val flussonicHls = Regex("""^(.+/)(index|video|mono)(-fmp4)?\.m3u8(\?.*)?$""")
    private val flussonicTs = Regex("""^(.+/)mpegts(\?.*)?$""")

    private fun flussonic(liveUrl: String, request: Request): String? {
        val start = request.startMs / 1000
        flussonicHls.matchEntire(liveUrl)?.let { m ->
            val (path, name, fmp4, query) = m.destructured
            return "$path$name-$start-${request.durationSec}$fmp4.m3u8$query"
        }
        flussonicTs.matchEntire(liveUrl)?.let { m ->
            val (path, query) = m.destructured
            return "${path}timeshift_abs-$start.ts$query"
        }
        return null
    }

    // Closing braces escaped: Android's ICU regex rejects a bare "}".
    private val placeholder = Regex("""\$?\{([a-zA-Z]+)(?::([^\}]*))?\}""")

    /** Replaces the placeholders of a `catchup-source` template. Unknown ones are left as they are. */
    fun fill(template: String, request: Request): String {
        val start = request.startMs / 1000
        val end = request.stopMs / 1000
        val now = request.nowMs / 1000
        val startUtc = ZonedDateTime.ofInstant(Instant.ofEpochMilli(request.startMs), ZoneOffset.UTC)
        return placeholder.replace(template) { m ->
            val name = m.groupValues[1]
            val arg = m.groupValues[2].takeIf { m.groups[2] != null }
            when (name) {
                "utc", "start", "timestamp" -> arg?.let { format(it, request.startMs) } ?: start.toString()
                "utcend", "end" -> arg?.let { format(it, request.stopMs) } ?: end.toString()
                "lutc", "now" -> arg?.let { format(it, request.nowMs) } ?: now.toString()
                "duration" -> (request.durationSec / (arg?.toLongOrNull()?.takeIf { it > 0 } ?: 1)).toString()
                "offset" -> ((now - start).coerceAtLeast(0) / (arg?.toLongOrNull()?.takeIf { it > 0 } ?: 1)).toString()
                "Y" -> "%04d".format(startUtc.year)
                "m" -> "%02d".format(startUtc.monthValue)
                "d" -> "%02d".format(startUtc.dayOfMonth)
                "H" -> "%02d".format(startUtc.hour)
                "M" -> "%02d".format(startUtc.minute)
                "S" -> "%02d".format(startUtc.second)
                else -> m.value
            }
        }
    }

    /** FORMAT letters Y m d H M S (UTC); other characters are kept. */
    private fun format(pattern: String, atMs: Long): String {
        val t = ZonedDateTime.ofInstant(Instant.ofEpochMilli(atMs), ZoneOffset.UTC)
        return buildString {
            for (ch in pattern) append(
                when (ch) {
                    'Y' -> "%04d".format(t.year)
                    'm' -> "%02d".format(t.monthValue)
                    'd' -> "%02d".format(t.dayOfMonth)
                    'H' -> "%02d".format(t.hour)
                    'M' -> "%02d".format(t.minute)
                    'S' -> "%02d".format(t.second)
                    else -> ch.toString()
                },
            )
        }
    }
}
