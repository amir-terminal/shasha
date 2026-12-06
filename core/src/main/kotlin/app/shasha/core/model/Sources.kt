package app.shasha.core.model

import app.shasha.core.security.Redactor

/**
 * A source the user added. Secrets (Xtream password, playlist and guide URLs that may embed a login)
 * are only held in memory here; the app stores them encrypted and never in its database.
 * [toString] is redacted.
 */
sealed interface SourceConfig {
    val id: String
    val name: String
    val kind: SourceKind

    /** Values to scrub from any message about this source. */
    val secrets: List<String>

    /** M3U/M3U8 playlist from a link, or from a file the app has already read ([url] null, see SourceSync). */
    class M3u(
        override val id: String,
        override val name: String,
        val url: String?,
        val epgUrl: String? = null,
        val userAgent: String? = null,
    ) : SourceConfig {
        override val kind = SourceKind.M3U
        /** Whole links, then the credential values inside them (stream links embed those, not the whole link). */
        override val secrets: List<String> get() =
            (listOfNotNull(url, epgUrl) + listOfNotNull(url, epgUrl).flatMap(::credentialParams)).distinct()
        override fun toString() = "M3u(id=$id, name=$name, url=${url?.let(Redactor::redact)})"
    }

    class Xtream(
        override val id: String,
        override val name: String,
        val credentials: XtreamCredentials,
        val userAgent: String? = null,
    ) : SourceConfig {
        override val kind = SourceKind.XTREAM
        override val secrets: List<String> get() = credentials.secrets
        override fun toString() = "Xtream(id=$id, name=$name, $credentials)"
    }

    class Xmltv(
        override val id: String,
        override val name: String,
        val url: String,
        val shiftMinutes: Int = 0,
    ) : SourceConfig {
        override val kind = SourceKind.XMLTV
        override val secrets: List<String> get() = listOf(url)
        override fun toString() = "Xmltv(id=$id, name=$name, url=${Redactor.redact(url)})"
    }

    class StremioAddon(
        override val id: String,
        override val name: String,
        val manifestUrl: String,
    ) : SourceConfig {
        override val kind = SourceKind.STREMIO_ADDON
        override val secrets: List<String> get() = emptyList()
        override fun toString() = "StremioAddon(id=$id, name=$name, manifestUrl=${Redactor.redact(manifestUrl)})"
    }
}

/** What a connection test or a sync found in a source. */
data class SourceSummary(
    val liveChannels: Int? = null,
    val movies: Int? = null,
    val series: Int? = null,
    val guideChannels: Int? = null,
    val account: XtreamAccount? = null,
    val addonName: String? = null,
    /** A Stremio addon's manifest, for the preview before installing. */
    val addon: AddonPreview? = null,
    /** Guide links announced by the playlist header (`url-tvg`). */
    val epgUrls: List<String> = emptyList(),
)

/** Result of "Test connection". Messages are redacted. */
sealed interface SourceTestResult {
    data class Ok(val summary: SourceSummary) : SourceTestResult
    data class AuthFailed(val message: String) : SourceTestResult
    data class Unreachable(val message: String) : SourceTestResult
    /** Reachable, but the content isn't what this source type expects (HTML page, empty file…). */
    data class Invalid(val message: String) : SourceTestResult
}

private val credentialParam = Regex("""(?i)[?&](?:username|user|password|pass|passwd|pwd|token|auth|key)=([^&#]+)""")

/** Values of credential-like query parameters, decoded. */
internal fun credentialParams(url: String): List<String> =
    credentialParam.findAll(url).map { java.net.URLDecoder.decode(it.groupValues[1], "UTF-8") }.toList()

/** What a Stremio addon offers, from its manifest: shown before installing. [resources] are Stremio's names (catalog, meta, stream, subtitles). */
data class AddonPreview(val name: String, val version: String, val description: String?, val catalogs: Int, val resources: List<String>)
