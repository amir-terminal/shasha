package app.shasha.core.parser

import app.shasha.core.model.EpgChannel
import app.shasha.core.model.EpisodeNumber
import app.shasha.core.model.Programme
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** Keep only programmes overlapping `[startMs, endMs)`, e.g. now − catch-up days … now + guide days. */
data class TimeWindow(val startMs: Long, val endMs: Long) {
    fun overlaps(start: Long, stop: Long): Boolean = stop > startMs && start < endMs
}

data class XmltvStats(val channels: Int, val programmes: Int, val skippedOutsideWindow: Int, val skippedInvalid: Int)

/** Detects gzip by its magic bytes `1F 8B`, never by file extension. */
object GzipSniffer {
    fun wrap(input: InputStream): InputStream {
        val buffered = if (input.markSupported()) input else BufferedInputStream(input)
        buffered.mark(2)
        val b1 = buffered.read()
        val b2 = buffered.read()
        buffered.reset()
        return if (b1 == 0x1F && b2 == 0x8B) BufferedInputStream(GZIPInputStream(buffered, 64 * 1024)) else buffered
    }
}

/**
 * Streaming XMLTV parser built on XmlPullParser (shipped by Android; kxml2 on the JVM).
 * Emits channels and programmes through callbacks so a large guide never sits in memory.
 *
 * @param newParser supplies a fresh pull parser. Defaults to the platform factory.
 */
class XmltvParser(private val newParser: () -> XmlPullParser = { XmlPullParserFactory.newInstance().newPullParser() }) {

    /**
     * @param shiftMinutes per-source time shift from Settings, added to every start/stop.
     */
    fun parse(
        input: InputStream,
        window: TimeWindow? = null,
        shiftMinutes: Int = 0,
        onChannel: (EpgChannel) -> Unit = {},
        onProgramme: (Programme) -> Unit,
    ): XmltvStats {
        val p = newParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        runCatching { p.setFeature(FEATURE_RELAXED, true) } // kxml2: tolerate sloppy entities
        p.setInput(GzipSniffer.wrap(input), null)

        var channels = 0
        var programmes = 0
        var outside = 0
        var invalid = 0
        val shiftMs = shiftMinutes * 60_000L

        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && p.depth == 2) {
                when (p.name) {
                    "channel" -> {
                        val ch = readChannel(p)
                        if (ch != null) {
                            onChannel(ch)
                            channels++
                        } else {
                            invalid++
                        }
                    }
                    "programme" -> {
                        val start = p.getAttributeValue(null, "start")?.let(XmltvTime::parse)
                        val stop = p.getAttributeValue(null, "stop")?.let(XmltvTime::parse)
                        val channel = p.getAttributeValue(null, "channel")?.trim()
                        if (start == null || channel.isNullOrEmpty()) {
                            invalid++
                            skipSubtree(p)
                        } else {
                            // Missing stop: treat as unknown length; the guide clamps it to the next programme.
                            val s = start + shiftMs
                            val e = (stop ?: start) + shiftMs
                            if (stop != null && e < s) {
                                invalid++
                                skipSubtree(p)
                            } else if (window != null && !window.overlaps(s, if (e == s) s + 1 else e)) {
                                outside++
                                skipSubtree(p)
                            } else {
                                val prog = readProgramme(p, channel, s, e)
                                if (prog != null) { onProgramme(prog); programmes++ } else invalid++
                            }
                        }
                    }
                    else -> skipSubtree(p)
                }
            }
            event = p.next()
        }
        return XmltvStats(channels, programmes, outside, invalid)
    }

    private fun readChannel(p: XmlPullParser): EpgChannel? {
        val id = p.getAttributeValue(null, "id")?.trim()
        val names = ArrayList<String>()
        var icon: String? = null
        forEachChild(p) { name ->
            when (name) {
                "display-name" -> readText(p).takeIf { it.isNotBlank() }?.let { names += it }
                "icon" -> { icon = p.getAttributeValue(null, "src"); skipSubtree(p) }
                else -> skipSubtree(p)
            }
        }
        if (id.isNullOrEmpty()) return null
        return EpgChannel(id, names, icon?.takeIf { it.isNotBlank() })
    }

    private fun readProgramme(p: XmlPullParser, channel: String, start: Long, stop: Long): Programme? {
        var title: String? = null
        var lang: String? = null
        var subTitle: String? = null
        var desc: String? = null
        val categories = ArrayList<String>()
        var episode: EpisodeNumber? = null
        var onscreen: EpisodeNumber? = null
        var icon: String? = null
        forEachChild(p) { name ->
            when (name) {
                "title" -> {
                    val l = p.getAttributeValue(null, "lang")
                    val t = readText(p)
                    if (title == null && t.isNotBlank()) { title = t; lang = l }
                }
                "sub-title" -> readText(p).takeIf { it.isNotBlank() }?.let { if (subTitle == null) subTitle = it }
                "desc" -> readText(p).takeIf { it.isNotBlank() }?.let { if (desc == null) desc = it }
                "category" -> readText(p).takeIf { it.isNotBlank() }?.let { if (it !in categories) categories += it }
                "episode-num" -> {
                    val system = p.getAttributeValue(null, "system")
                    val text = readText(p)
                    when (system) {
                        "xmltv_ns" -> episode = parseXmltvNs(text) ?: episode
                        "onscreen" -> onscreen = parseOnscreen(text) ?: onscreen
                    }
                }
                "icon" -> { icon = p.getAttributeValue(null, "src"); skipSubtree(p) }
                else -> skipSubtree(p)
            }
        }
        val t = title ?: return null
        return Programme(
            channelId = channel,
            startMs = start,
            stopMs = stop,
            title = t,
            subTitle = subTitle,
            description = desc,
            categories = categories,
            episode = episode ?: onscreen,
            icon = icon?.takeIf { it.isNotBlank() },
            language = lang,
        )
    }

    /** Calls [block] at each direct child START_TAG; the block must consume the child (readText/skipSubtree). */
    private inline fun forEachChild(p: XmlPullParser, block: (String) -> Unit) {
        val depth = p.depth
        while (true) {
            val ev = p.next()
            if (ev == XmlPullParser.END_DOCUMENT) return
            if (ev == XmlPullParser.END_TAG && p.depth == depth) return
            if (ev == XmlPullParser.START_TAG && p.depth == depth + 1) block(p.name)
        }
    }

    /** Text content of the current element (child elements are skipped). Leaves the parser on its END_TAG. */
    private fun readText(p: XmlPullParser): String {
        val depth = p.depth
        val sb = StringBuilder()
        while (true) {
            val ev = p.next()
            when {
                ev == XmlPullParser.END_DOCUMENT -> break
                ev == XmlPullParser.END_TAG && p.depth == depth -> break
                (ev == XmlPullParser.TEXT || ev == XmlPullParser.CDSECT) && p.depth == depth -> sb.append(p.text)
            }
        }
        return sb.toString().trim()
    }

    private fun skipSubtree(p: XmlPullParser) {
        if (p.eventType != XmlPullParser.START_TAG) return
        val depth = p.depth
        while (true) {
            val ev = p.next()
            if (ev == XmlPullParser.END_DOCUMENT) return
            if (ev == XmlPullParser.END_TAG && p.depth == depth) return
        }
    }

    internal companion object {
        const val FEATURE_RELAXED = "http://xmlpull.org/v1/doc/features.html#relaxed"

        /** `xmltv_ns` is zero-based "season.episode.part", each optionally "n/total". "1.4." → S2 E5. */
        fun parseXmltvNs(text: String): EpisodeNumber? {
            val parts = text.split('.')
            if (parts.size < 2) return null
            fun num(s: String): Int? = s.substringBefore('/').trim().toIntOrNull()?.plus(1)
            val season = num(parts[0])
            val episode = num(parts[1])
            return if (season == null && episode == null) null else EpisodeNumber(season, episode)
        }

        private val onscreenRegex = Regex("""(?i)S\s*(\d+)\s*[ .:-]?\s*E\s*(\d+)""")

        /** "S02E05", "S2 E5", "s2.e5". */
        fun parseOnscreen(text: String): EpisodeNumber? =
            onscreenRegex.find(text)?.let { EpisodeNumber(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
    }
}
