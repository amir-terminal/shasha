package app.shasha.core.service

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.GZIPInputStream

/** Where a subtitle comes from: inside the stream, or a file from a subtitles addon. */
enum class SubtitleOrigin { EMBEDDED, ADDON }

data class SubtitleOption(
    val id: String,
    /** As given by the stream or addon ("ara", "Arabic", "pt-BR"…). */
    val language: String?,
    val label: String,
    val origin: SubtitleOrigin,
    /** Position of the addon in the user's addon order (0 for embedded). */
    val addonOrder: Int = 0,
    /** Hearing-impaired or forced tracks rank after plain ones of the same language. */
    val special: Boolean = false,
) {
    val lang: String? get() = Languages.normalize(language)
}

/** Language codes and names → ISO 639-1. */
object Languages {
    private val map = mapOf(
        "ar" to "ar", "ara" to "ar", "arabic" to "ar", "العربية" to "ar",
        "en" to "en", "eng" to "en", "english" to "en",
        "fr" to "fr", "fre" to "fr", "fra" to "fr", "french" to "fr", "français" to "fr", "francais" to "fr",
        "es" to "es", "spa" to "es", "spanish" to "es", "español" to "es",
        "de" to "de", "ger" to "de", "deu" to "de", "german" to "de", "deutsch" to "de",
        "it" to "it", "ita" to "it", "italian" to "it",
        "pt" to "pt", "por" to "pt", "pob" to "pt", "portuguese" to "pt",
        "tr" to "tr", "tur" to "tr", "turkish" to "tr",
        "nl" to "nl", "dut" to "nl", "nld" to "nl", "dutch" to "nl",
        "ru" to "ru", "rus" to "ru", "russian" to "ru",
        "pl" to "pl", "pol" to "pl", "polish" to "pl",
        "fa" to "fa", "per" to "fa", "fas" to "fa", "persian" to "fa", "farsi" to "fa",
        "he" to "he", "heb" to "he", "hebrew" to "he",
        "hi" to "hi", "hin" to "hi", "hindi" to "hi",
        "ur" to "ur", "urd" to "ur", "urdu" to "ur",
        "el" to "el", "gre" to "el", "ell" to "el", "greek" to "el",
        "ro" to "ro", "rum" to "ro", "ron" to "ro", "romanian" to "ro",
        "sv" to "sv", "swe" to "sv", "swedish" to "sv",
        "zh" to "zh", "chi" to "zh", "zho" to "zh", "chinese" to "zh",
        "ja" to "ja", "jpn" to "ja", "japanese" to "ja",
        "ko" to "ko", "kor" to "ko", "korean" to "ko",
    )

    fun normalize(raw: String?): String? {
        val s = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "und" } ?: return null
        map[s]?.let { return it }
        val base = s.substringBefore('-').substringBefore('_')
        return map[base] ?: base.takeIf { it.length == 2 }
    }
}

object SubtitleRanker {
    /**
     * Best first: languages in [preferred] order (profile language first), then embedded before addon
     * files, plain before forced/SDH, then addon order; other languages keep their given order.
     */
    fun rank(options: List<SubtitleOption>, preferred: List<String>): List<SubtitleOption> {
        val prefs = preferred.mapNotNull(Languages::normalize).distinct()
        return options.withIndex().sortedWith(
            compareBy<IndexedValue<SubtitleOption>>(
                { prefs.indexOf(it.value.lang).let { i -> if (i < 0) Int.MAX_VALUE else i } },
                { if (it.value.origin == SubtitleOrigin.EMBEDDED) 0 else 1 },
                { if (it.value.special) 1 else 0 },
                { it.value.addonOrder },
                { it.index },
            ),
        ).map { it.value }
    }

    /**
     * The subtitle to turn on by itself: a saved choice for this series wins (null = Off), else the best
     * track in a preferred language when [autoOn], else none.
     */
    fun pick(options: List<SubtitleOption>, preferred: List<String>, autoOn: Boolean, savedLang: String?, savedOff: Boolean): SubtitleOption? {
        if (savedOff) return null
        val ranked = rank(options, listOfNotNull(savedLang) + preferred)
        savedLang?.let { lang -> ranked.firstOrNull { it.lang == Languages.normalize(lang) }?.let { return it } }
        if (!autoOn) return null
        val prefs = preferred.mapNotNull(Languages::normalize)
        return ranked.firstOrNull { it.lang != null && it.lang in prefs }
    }
}

/** One subtitle line on screen. */
data class Cue(val startMs: Long, val endMs: Long, val text: String)

/**
 * SubRip (.srt) and WebVTT (.vtt) files from subtitles addons, shown by the app itself so manual sync can
 * move them both ways.
 */
object SubtitleFile {
    private val time = Regex("""(?:(\d{1,2}):)?(\d{1,2}):(\d{2})[,.](\d{1,3})""")
    private val arrow = Regex("""^\s*(\S+)\s*-->\s*(\S+)""")
    private val tags = Regex("""<[^>]+>|\{\\[^}]*\}""")

    fun parse(text: String): List<Cue> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').lines()
        val cues = ArrayList<Cue>()
        var i = 0
        while (i < lines.size) {
            val m = arrow.find(lines[i])
            if (m == null) { i++; continue }
            val start = parseTime(m.groupValues[1])
            val end = parseTime(m.groupValues[2])
            i++
            val body = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank()) {
                // A missing blank line before the next cue: its number line then its timing line.
                if (i + 1 < lines.size && arrow.containsMatchIn(lines[i + 1]) && lines[i].trim().all { it.isDigit() }) break
                if (arrow.containsMatchIn(lines[i])) break
                if (body.isNotEmpty()) body.append('\n')
                body.append(lines[i].trim())
                i++
            }
            val clean = tags.replace(body.toString(), "").trim()
            if (start != null && end != null && end > start && clean.isNotEmpty()) cues += Cue(start, end, clean)
        }
        return cues.sortedBy { it.startMs }
    }

    private fun parseTime(s: String): Long? {
        val m = time.matchEntire(s.trim()) ?: return null
        val h = m.groupValues[1].toLongOrNull() ?: 0
        val min = m.groupValues[2].toLong()
        val sec = m.groupValues[3].toLong()
        val ms = m.groupValues[4].padEnd(3, '0').toLong()
        return ((h * 60 + min) * 60 + sec) * 1000 + ms
    }

    /** Lines showing at [positionMs] with the cues moved by [offsetMs] (positive = later). */
    fun at(cues: List<Cue>, positionMs: Long, offsetMs: Long = 0): List<Cue> {
        val t = positionMs - offsetMs
        // Cues are sorted by start: find the last one starting at or before t, look back for overlaps.
        var lo = 0
        var hi = cues.size - 1
        var last = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].startMs <= t) { last = mid; lo = mid + 1 } else hi = mid - 1
        }
        if (last < 0) return emptyList()
        val out = ArrayList<Cue>(2)
        var j = last
        while (j >= 0 && last - j < 20) {
            val c = cues[j]
            if (t < c.endMs) out += c
            j--
        }
        return out.reversed()
    }

    /**
     * Bytes → text: gunzips when needed, honours a BOM, tries UTF-8, and falls back to the usual legacy
     * code page for the language (Windows-1256 for Arabic, Persian and Urdu; Windows-1252 otherwise).
     */
    fun decode(bytes: ByteArray, language: String? = null): String {
        val raw = if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
        } else bytes
        if (raw.size >= 3 && raw[0] == 0xEF.toByte() && raw[1] == 0xBB.toByte() && raw[2] == 0xBF.toByte()) {
            return String(raw, 3, raw.size - 3, Charsets.UTF_8)
        }
        if (raw.size >= 2 && raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte()) return String(raw, 2, raw.size - 2, Charsets.UTF_16LE)
        if (raw.size >= 2 && raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte()) return String(raw, 2, raw.size - 2, Charsets.UTF_16BE)
        try {
            return Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(raw)).toString()
        } catch (_: CharacterCodingException) {
            val legacy = if (Languages.normalize(language) in setOf("ar", "fa", "ur")) "windows-1256" else "windows-1252"
            return String(raw, Charset.forName(legacy))
        }
    }
}
