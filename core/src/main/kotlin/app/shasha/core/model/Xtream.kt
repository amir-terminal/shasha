package app.shasha.core.model

import app.shasha.core.security.Redactor

/**
 * Xtream Codes login. Held in memory only; persisted through the app's encrypted SecretStore.
 * [toString] never prints the username or password.
 */
class XtreamCredentials(server: String, val username: String, val password: String) {
    /** Normalized base URL: scheme added, trailing slash and pasted API paths removed. */
    val server: String = normalizeServer(server)

    /** Values to scrub from any text before it is logged or shown. */
    val secrets: List<String> get() = listOf(username, password)

    override fun toString(): String = "XtreamCredentials(server=${Redactor.redact(server)}, username=***, password=***)"

    override fun equals(other: Any?): Boolean =
        other is XtreamCredentials && other.server == server && other.username == username && other.password == password

    override fun hashCode(): Int = (server.hashCode() * 31 + username.hashCode()) * 31 + password.hashCode()

    companion object {
        fun normalizeServer(raw: String): String {
            var s = raw.trim()
            if (!s.contains("://")) s = "http://$s"
            // People paste the full API or playlist link; keep only scheme://host[:port][/path-prefix].
            s = s.substringBefore('?')
            for (suffix in listOf("/player_api.php", "/get.php", "/xmltv.php", "/panel_api.php")) {
                if (s.endsWith(suffix, ignoreCase = true)) s = s.dropLast(suffix.length)
            }
            return s.trimEnd('/')
        }
    }
}

/** From `user_info`. */
data class XtreamAccount(
    val authenticated: Boolean,
    val status: String?,
    /** Unix seconds; null = never expires / unknown. */
    val expiresAtSec: Long?,
    val activeConnections: Int?,
    val maxConnections: Int?,
    val isTrial: Boolean,
    val createdAtSec: Long?,
    val allowedFormats: List<String>,
    /** From `server_info`, e.g. "Europe/London". VERIFY: used for catch-up URLs. */
    val serverTimezone: String?,
) {
    /** Whole days until expiry (floor), negative when expired, null when no expiry date. */
    fun daysUntilExpiry(nowMs: Long): Long? = expiresAtSec?.let { Math.floorDiv(it * 1000 - nowMs, DAY_MS) }

    /** Warn 7 days before expiry (Source health + Home banner). */
    fun expiresSoon(nowMs: Long, warnDays: Int = 7): Boolean =
        daysUntilExpiry(nowMs)?.let { it < warnDays } ?: false

    /** True when Multiview with [tiles] players would exceed the plan's connection limit. */
    fun wouldExceedConnections(tiles: Int): Boolean = maxConnections?.let { it in 1 until tiles } ?: false

    private companion object { const val DAY_MS = 86_400_000L }
}

data class XtreamCategory(val id: String, val name: String, val parentId: String?)

data class XtreamLiveStream(
    val streamId: Long,
    val name: String,
    val number: Int?,
    val icon: String?,
    val epgChannelId: String?,
    val categoryId: String?,
    val tvArchive: Boolean,
    val tvArchiveDays: Int,
)

data class XtreamVodStream(
    val streamId: Long,
    val name: String,
    val icon: String?,
    val categoryId: String?,
    val rating: String?,
    val containerExtension: String,
    val addedSec: Long?,
    val tmdbId: String?,
)

data class XtreamSeries(
    val seriesId: Long,
    val name: String,
    val cover: String?,
    val categoryId: String?,
    val plot: String?,
    val genre: String?,
    val releaseDate: String?,
    val rating: String?,
    val backdrop: String?,
    val tmdbId: String?,
    /** `last_modified`, Unix seconds: when the series last got an episode. */
    val lastModifiedSec: Long? = null,
)

data class XtreamVodInfo(
    val streamId: Long,
    val name: String,
    val plot: String?,
    val genre: String?,
    val releaseDate: String?,
    val durationSecs: Int?,
    val cover: String?,
    val backdrop: String?,
    val rating: String?,
    val tmdbId: String?,
    val containerExtension: String,
    /** YouTube video id from `youtube_trailer` (some panels store a full link; see [Trailers.youTubeId]). */
    val trailer: String? = null,
)

data class XtreamEpisode(
    val id: Long,
    val season: Int,
    val episode: Int,
    val title: String,
    val containerExtension: String,
    val durationSecs: Int?,
    val plot: String?,
    val image: String?,
)

data class XtreamSeriesInfo(
    val name: String,
    val plot: String?,
    val cover: String?,
    val backdrop: String?,
    val genre: String?,
    val releaseDate: String?,
    val rating: String?,
    val tmdbId: String?,
    /** Episodes by season number, seasons ascending, episodes ascending. */
    val episodes: Map<Int, List<XtreamEpisode>>,
    val trailer: String? = null,
)
