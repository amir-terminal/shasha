package app.shasha.core.client

import app.shasha.core.model.AddonPreview
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceSummary
import app.shasha.core.model.SourceTestResult
import app.shasha.core.parser.M3uKind
import app.shasha.core.parser.M3uParser
import app.shasha.core.parser.TimeWindow
import app.shasha.core.parser.XmltvParser
import app.shasha.core.security.Redactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okio.buffer
import okio.source
import java.io.InputStream

/**
 * Opens playlist/guide locations that are not http(s), e.g. a `content://` file the user picked.
 * Returns null when the location can't be read.
 */
fun interface LocalOpener {
    fun open(location: String): InputStream?
}

internal fun isRemote(location: String): Boolean =
    location.startsWith("http://", ignoreCase = true) || location.startsWith("https://", ignoreCase = true)

/** "Test connection" for every source type. Never throws; messages are redacted. */
class SourceTester(
    private val http: OkHttpClient,
    private val localOpener: LocalOpener = LocalOpener { null },
    private val xmltvParser: () -> XmltvParser = { XmltvParser() },
) {

    /** Runs on [Dispatchers.IO]: local files and playlist bodies are read with blocking I/O. */
    suspend fun test(config: SourceConfig): SourceTestResult = withContext(Dispatchers.IO) { testBlocking(config) }

    private suspend fun testBlocking(config: SourceConfig): SourceTestResult = try {
        SourceTestResult.Ok(
            when (config) {
                is SourceConfig.M3u -> testM3u(config)
                is SourceConfig.Xtream -> testXtream(config)
                is SourceConfig.Xmltv -> testXmltv(config)
                is SourceConfig.StremioAddon -> testAddon(config)
            },
        )
    } catch (e: SourceException.AuthFailed) {
        SourceTestResult.AuthFailed(clean(e, config))
    } catch (e: SourceException.Network) {
        SourceTestResult.Unreachable(clean(e, config))
    } catch (e: SourceException.Http) {
        if (e.code == 404) SourceTestResult.Unreachable(clean(e, config)) else SourceTestResult.Invalid(clean(e, config))
    } catch (e: SourceException) {
        SourceTestResult.Invalid(clean(e, config))
    }

    private fun clean(e: Exception, config: SourceConfig): String =
        Redactor.redact(e.message ?: e.javaClass.simpleName, config.secrets)

    private suspend fun testM3u(config: SourceConfig.M3u): SourceSummary {
        val url = config.url ?: throw SourceException.Malformed("No playlist link or file")
        var live = 0
        var vod = 0
        var epg: List<String> = emptyList()
        val read: (InputStream) -> Unit = { input ->
            M3uParser().parse(input.source().buffer(), { epg = it.epgUrls }) { if (it.kind == M3uKind.LIVE) live++ else vod++ }
        }
        if (isRemote(url)) {
            val headers = config.userAgent?.let { mapOf("User-Agent" to it) } ?: emptyMap()
            http.getAndRead(url, headers, config.secrets) { read(it.body.byteStream()) }
        } else {
            readLocal(url, read)
        }
        if (live + vod == 0) throw SourceException.Malformed("This doesn't look like a playlist: no channels found")
        return SourceSummary(liveChannels = live, movies = vod, epgUrls = epg)
    }

    private suspend fun testXtream(config: SourceConfig.Xtream): SourceSummary {
        val client = XtreamClient(http, config.credentials, config.id, config.userAgent)
        return SourceSummary(account = client.account())
    }

    private suspend fun testXmltv(config: SourceConfig.Xmltv): SourceSummary {
        var channels = 0
        val read: (InputStream) -> Unit = { input ->
            // Counting channels only; programmes outside an empty window are skipped cheaply.
            xmltvParser().parse(input, window = TimeWindow(0, 0), onChannel = { channels++ }) {}
        }
        if (isRemote(config.url)) http.getAndRead(config.url, secrets = config.secrets) { read(it.body.byteStream()) }
        else readLocal(config.url, read)
        if (channels == 0) throw SourceException.Malformed("This doesn't look like an XMLTV guide: no channels found")
        return SourceSummary(guideChannels = channels)
    }

    private fun readLocal(location: String, read: (InputStream) -> Unit) {
        val input = localOpener.open(location) ?: throw SourceException.Network("The file can't be opened", null)
        try {
            input.use(read)
        } catch (e: SourceException) {
            throw e
        } catch (e: Exception) {
            throw SourceException.Malformed("Unreadable file: ${e.javaClass.simpleName}", null)
        }
    }

    private suspend fun testAddon(config: SourceConfig.StremioAddon): SourceSummary {
        val addon = StremioAddonClient(http).fetchManifest(config.manifestUrl)
        val m = addon.manifest
        val resources = (m.resources.map { it.name } + if (m.catalogs.isNotEmpty()) listOf("catalog") else emptyList()).distinct()
        return SourceSummary(addonName = m.name, addon = AddonPreview(m.name, m.version, m.description?.takeIf { it.isNotBlank() }, m.catalogs.size, resources))
    }
}
