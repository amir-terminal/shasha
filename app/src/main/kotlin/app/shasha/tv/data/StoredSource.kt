package app.shasha.tv.data

import app.shasha.core.model.Quality
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamFormat
import app.shasha.core.model.StreamKind
import app.shasha.core.model.XtreamCredentials
import app.shasha.core.security.SecretTemplate
import app.shasha.tv.data.db.SourceEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Everything secret about one source, stored encrypted as JSON in SecretStore. */
@Serializable
data class SourceSecrets(
    val url: String? = null,
    val epgUrl: String? = null,
    val server: String? = null,
    val username: String? = null,
    val password: String? = null,
    val manifestUrl: String? = null,
    /** Guide links from the playlist header, for the daily guide-only refresh. */
    val headerGuides: List<String> = emptyList(),
)

internal val storeJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

fun SourceConfig.toSecrets(): SourceSecrets = when (this) {
    is SourceConfig.M3u -> SourceSecrets(url = url, epgUrl = epgUrl)
    is SourceConfig.Xtream -> SourceSecrets(server = credentials.server, username = credentials.username, password = credentials.password)
    is SourceConfig.Xmltv -> SourceSecrets(url = url)
    is SourceConfig.StremioAddon -> SourceSecrets(manifestUrl = manifestUrl)
}

/** Rebuilds the config from its row and its secrets; null if the secrets are missing or unreadable. */
fun SourceEntity.toConfig(secrets: SourceSecrets?): SourceConfig? {
    secrets ?: return null
    return when (SourceKind.valueOf(kind)) {
        SourceKind.M3U -> SourceConfig.M3u(id, name, secrets.url, secrets.epgUrl, userAgent)
        SourceKind.XTREAM -> {
            val server = secrets.server ?: return null
            SourceConfig.Xtream(id, name, XtreamCredentials(server, secrets.username.orEmpty(), secrets.password.orEmpty()), userAgent)
        }
        SourceKind.XMLTV -> SourceConfig.Xmltv(id, name, secrets.url ?: return null, shiftMinutes)
        SourceKind.STREMIO_ADDON -> SourceConfig.StremioAddon(id, name, secrets.manifestUrl ?: return null)
    }
}

/** Host shown in lists ("tv.example.com", "USB file"). Never a full link. */
fun SourceConfig.displayHost(): String? {
    val link = when (this) {
        is SourceConfig.M3u -> url
        is SourceConfig.Xtream -> credentials.server
        is SourceConfig.Xmltv -> url
        is SourceConfig.StremioAddon -> manifestUrl
    } ?: return null
    if (link.startsWith("content://") || link.startsWith("file://")) return FILE_HOST
    return link.toHttpUrlOrNull()?.host
}

const val FILE_HOST = "file"

/** A stream as stored in Room: links and header values sealed. */
@Serializable
data class StoredStream(
    val kind: String,
    val url: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val quality: String = Quality.UNKNOWN.name,
    val format: String = StreamFormat.UNKNOWN.name,
    val label: String = "",
    val detail: String = "",
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val bingeGroup: String? = null,
)

/** Seals links with the source's secrets; see [SecretTemplate]. */
class StreamSealer(config: SourceConfig?) {
    private val secrets: List<String> = config?.secrets.orEmpty()
    private val user = (config as? SourceConfig.Xtream)?.credentials?.username
    private val pass = (config as? SourceConfig.Xtream)?.credentials?.password

    fun seal(text: String): String = SecretTemplate.seal(text, secrets, user, pass)

    fun encode(streams: List<StreamCandidate>): String = storeJson.encodeToString(
        streams.map { s ->
            StoredStream(
                kind = s.kind.name,
                url = s.url?.let(::seal),
                headers = s.headers.mapValues { seal(it.value) },
                quality = s.quality.name,
                format = s.format.name,
                label = s.label,
                detail = s.detail,
                infoHash = s.infoHash,
                fileIdx = s.fileIdx,
                bingeGroup = s.bingeGroup,
            )
        },
    )

    companion object {
        /** Opens stored streams for playback. [secrets] = the source config's `secrets`. */
        fun decode(json: String, sourceId: String, sourceKind: SourceKind, secrets: List<String>): List<StreamCandidate> =
            runCatching { storeJson.decodeFromString<List<StoredStream>>(json) }.getOrDefault(emptyList()).map { s ->
                StreamCandidate(
                    sourceId = sourceId,
                    sourceKind = sourceKind,
                    kind = StreamKind.valueOf(s.kind),
                    url = s.url?.let { SecretTemplate.open(it, secrets) },
                    headers = s.headers.mapValues { SecretTemplate.open(it.value, secrets) },
                    quality = Quality.valueOf(s.quality),
                    format = StreamFormat.valueOf(s.format),
                    label = s.label,
                    detail = s.detail,
                    infoHash = s.infoHash,
                    fileIdx = s.fileIdx,
                    bingeGroup = s.bingeGroup,
                )
            }
    }
}
