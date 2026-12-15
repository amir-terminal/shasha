package app.shasha.tv.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamFormat
import okhttp3.OkHttpClient

/** What a MediaItem carries: the stream and whether to force HLS (an extension-less link that wasn't TS). */
data class StreamTag(val candidate: StreamCandidate, val forceHls: Boolean = false)

/**
 * Builds the MediaItem for a stream. The id is a hash, never the link, because MediaItem ids can end up
 * in logs; the link (which may hold an Xtream login) only goes into the request.
 */
fun mediaItemFor(candidate: StreamCandidate, forceHls: Boolean = false): MediaItem {
    val url = requireNotNull(candidate.url)
    val format = if (forceHls) StreamFormat.HLS else candidate.format
    return MediaItem.Builder()
        .setUri(url)
        .setMediaId("s" + candidate.historyKey.hashCode().toUInt().toString(16))
        .setMimeType(
            when (format) {
                StreamFormat.HLS -> MimeTypes.APPLICATION_M3U8
                StreamFormat.DASH -> MimeTypes.APPLICATION_MPD
                StreamFormat.MPEG_TS -> MimeTypes.VIDEO_MP2T
                else -> null
            },
        )
        .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(LIVE_OFFSET_MS).build())
        .setTag(StreamTag(candidate, forceHls))
        .build()
}

private const val LIVE_OFFSET_MS = 8_000L

/**
 * Picks HLS, DASH or progressive (MPEG-TS, MP4…) per item and sends that stream's own headers
 * (User-Agent, Referer, Stremio `proxyHeaders`) through the shared OkHttp client.
 */
@OptIn(UnstableApi::class)
class ShashaMediaSourceFactory(private val http: OkHttpClient) : MediaSource.Factory {
    private var drm: DrmSessionManagerProvider? = null
    // Fail fast so the fallback can try another source instead of retrying a dead one for a minute.
    private var errors: LoadErrorHandlingPolicy = DefaultLoadErrorHandlingPolicy(2)

    private val extractors = DefaultExtractorsFactory()
        .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)

    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory = apply { drm = provider }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory = apply { errors = policy }

    override fun getSupportedTypes(): IntArray = intArrayOf(C.CONTENT_TYPE_HLS, C.CONTENT_TYPE_DASH, C.CONTENT_TYPE_OTHER)

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val tag = mediaItem.localConfiguration?.tag as? StreamTag
        val headers = tag?.candidate?.headers.orEmpty()
        val userAgent = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
        val data = OkHttpDataSource.Factory(http)
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) })
        val factory: MediaSource.Factory = when (mediaItem.localConfiguration?.mimeType) {
            MimeTypes.APPLICATION_M3U8 -> HlsMediaSource.Factory(data).setAllowChunklessPreparation(true)
            MimeTypes.APPLICATION_MPD -> DashMediaSource.Factory(data)
            else -> ProgressiveMediaSource.Factory(data, extractors)
        }
        drm?.let(factory::setDrmSessionManagerProvider)
        factory.setLoadErrorHandlingPolicy(errors)
        return factory.createMediaSource(mediaItem)
    }
}
