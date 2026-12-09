package app.shasha.core.service

import java.text.Normalizer

/**
 * A channel name as people should read it, with what the provider packed into the raw name pulled out:
 * `"UK: SKY SPORTS NEWS ᴴᴰ"` → text "Sky Sports News", region "UK", tags {HD}.
 */
data class CleanName(val text: String, val region: String?, val tags: Set<String>)

/**
 * Display names for provider channels and titles. Providers decorate names with region prefixes
 * ("UK:", "4K-AR:", "IN-PREM:"), superscript tags ("ᴴᴰ", "ᴿᴬᵂ", "⁴ᴷ"), banners ("#### … ####"),
 * emoji inside words ("Sp⚽rts") and event lines ("NEXT | … | FR: MAX PPV 6"). Matching keeps using
 * [NameNormalizer.channelKey]; this is only what the screen shows.
 */
object DisplayNames {

    /** Quality and stream tags, as they appear once superscripts are folded. */
    private val knownTags = mapOf(
        "hd" to "HD", "fhd" to "FHD", "uhd" to "4K", "sd" to "SD", "4k" to "4K", "8k" to "8K", "hevc" to "HEVC",
        "h265" to "HEVC", "h.265" to "HEVC", "raw" to "RAW", "lq" to "LQ", "hq" to "HQ", "1080p" to "FHD", "1080i" to "FHD",
        "720p" to "HD", "2160p" to "4K", "50fps" to "50FPS", "60fps" to "60FPS", "multi" to "MULTI", "vip" to "VIP",
        "backup" to "BACKUP",
    )
    private val tagToken = Regex(
        """(?i)(?<![\p{L}\p{N}])\*?(uhd|fhd|hd|sd|4k|8k|hevc|h\.?265|raw|lq|hq|1080[pi]|720p|2160p|50\s?fps|60\s?fps|multi|vip|backup)\*?(?![\p{L}\p{N}])""",
    )
    /** "UK:", "4K-AR:", "IN-PREM:", "AR-TR-D:", "HINDI:", "◉:" — upper-case, no spaces, then ':' or '|'. */
    private val prefix = Regex("""^\s*([\p{Lu}\p{N}◉●]{1,8}(?:-[\p{Lu}\p{N}]{1,8}){0,3}|\p{Lu}{2}(?: \p{Lu}{2}){1,2})\s*[:|]\s*""")
    private val banner = Regex("""[#=*~_]{2,}|[◉●★☆►▶♦◆|]+""")
    private val shortNote = Regex("""\(\s*[\p{Lu}\p{N}]{1,4}\s*\)""")
    /** iptv-org names: "(576i)", "(270p)" (720p and up become tags first) and "[Not 24/7]", "[Geo-blocked]". */
    private val resolution = Regex("""(?i)\(\s*\d{3,4}[pi]\s*\)""")
    private val iptvOrgNote = Regex("""(?i)\[\s*(?:not 24/7|geo-blocked)\s*]""")
    /** Brackets a tag was taken out of: "beIN Sports 1 France (720p)" → "… ( )". */
    private val emptyBrackets = Regex("""\(\s*\)|\[\s*]""")
    private val spaces = Regex("""\s+""")
    private val ballInWord = Regex("""(?<=\p{L})[⚽🏀⚾🎾](?=\p{L})""")
    /** Short words that are words, not acronyms: "THE RESIDENT" → "The Resident", "AL KASS" → "Al Kass". */
    /** Brands written in capitals that are longer than three letters. */
    private val acronyms = setOf("dazn", "espn", "cnbc", "cbbc", "uefa", "fifa", "nasa", "rtve", "nbcsn", "ufc", "wwe", "tsn", "mtv", "abc", "nhk", "kbs", "itv", "rai", "rtl", "arte", "france", "tf", "osn", "ntv", "trt", "atv", "nrj", "bfm", "lci", "skynews").filter { it.length >= 4 && it != "france" && it != "arte" }.toSet()
    private val smallWords = setOf("the", "and", "of", "al", "el", "la", "le", "de", "du", "des", "on", "in", "to", "for", "my", "one", "two", "by", "a", "an", "et", "con", "del", "los", "las", "das", "der", "die",
        "sky", "sat", "max", "box", "now", "new", "fox", "fun", "top", "hit", "pop", "art", "war", "sun", "red", "big", "joy", "kid", "gold", "web", "net", "old", "man", "day", "go")
    private val dangling = Regex("""^[\s\-–—:/.,]+|[\s\-–—:/.,]+$""")
    private val slashBetweenGaps = Regex("""\s/\s|^/|/$""")

    fun channel(raw: String): CleanName {
        var s = raw.trim()
        // Event lines: keep the part that names the channel ("NEXT | … | FR: MAX PPV 6" → "FR: MAX PPV 6").
        if ('|' in s) {
            val parts = s.split('|').map { it.trim() }.filter { it.isNotEmpty() }
            val named = parts.lastOrNull { prefix.containsMatchIn(it) }
            if (named != null && parts.size > 1) s = s.substring(s.lastIndexOf(named))
        }
        val tags = LinkedHashSet<String>()
        s = foldSuperscripts(s, tags)
        var region: String? = null
        prefix.find(s)?.let { m ->
            val code = m.groupValues[1]
            code.split('-', ' ').forEach { part -> knownTags[part.lowercase()]?.let(tags::add) }
            region = code.split('-', ' ').firstOrNull { it.length in 2..3 && it.all(Char::isLetter) && it.lowercase() !in knownTags }
            s = s.substring(m.range.last + 1)
        }
        s = ballInWord.replace(s) { m -> if (s.getOrNull(m.range.first - 1)?.isUpperCase() == true) "O" else "o" }
        s = tagToken.replace(s) { m -> knownTags[m.groupValues[1].lowercase().replace(" ", "")]?.let(tags::add); " " }
        s = shortNote.replace(s, " ")
        s = resolution.replace(s, " ")
        s = iptvOrgNote.replace(s, " ")
        s = emptyBrackets.replace(s, " ")
        s = banner.replace(s, " ")
        s = slashBetweenGaps.replace(s, " ")
        s = spaces.replace(s, " ")
        s = dangling.replace(s, "")
        s = caseFix(s)
        if (s.isBlank()) s = raw.trim()
        return CleanName(s, region, tags)
    }

    /** A movie or series title: prefix, superscripts and quality tags gone; "(2021)" and the rest kept. */
    fun title(raw: String): String {
        val tags = HashSet<String>()
        var s = foldSuperscripts(raw.trim(), tags)
        prefix.find(s)?.let { s = s.substring(it.range.last + 1) }
        s = tagToken.replace(s, " ")
        s = banner.replace(s, " ")
        s = spaces.replace(s, " ")
        s = dangling.replace(s, "")
        s = caseFix(s)
        return s.ifBlank { raw.trim() }
    }

    /**
     * Runs of superscript or modifier letters ("ᴴᴰ", "⁴ᴷ", "ʰᵉᵛᶜ", "⁽ᴮᴷ⁾") are always provider tags:
     * known ones go to [tags], the rest are dropped. Other compatibility characters are folded (NFKC).
     */
    private fun foldSuperscripts(text: String, tags: MutableSet<String>): String {
        val out = StringBuilder(text.length)
        val run = StringBuilder()
        fun flush() {
            if (run.isEmpty()) return
            val folded = Normalizer.normalize(run, Normalizer.Form.NFKC).trim().trim('(', ')')
            knownTags[folded.lowercase()]?.let(tags::add)
            out.append(' ')
            run.setLength(0)
        }
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (isSuperscript(cp)) run.appendCodePoint(cp) else if (run.isNotEmpty() && cp == ' '.code && i + 1 < text.length && isSuperscript(text.codePointAt(i + 1))) {
                flush() // "ᴮᴱ ⱽᴵᴾ": two runs
            } else {
                flush(); out.appendCodePoint(cp)
            }
            i += Character.charCount(cp)
        }
        flush()
        return Normalizer.normalize(out, Normalizer.Form.NFKC)
    }

    private fun isSuperscript(cp: Int): Boolean = when (cp) {
        in 0x1D2C..0x1D6A, in 0x02B0..0x02FF, in 0x2070..0x209F, 0x00B2, 0x00B3, 0x00B9, 0x2C7D, in 0x1D9B..0x1DBF -> true
        else -> false
    }

    /**
     * Shouting words ("SKY SPORTS NEWS", "beIN SPORTS") read as "Sky Sports News", "beIN Sports". Short
     * acronyms stay ("MBC", "TV", "HBO", "F1"); short real words follow the case of the rest ("LA LIGA" → "La Liga").
     */
    private fun caseFix(s: String): String {
        val words = s.split(' ')
        val shouting = words.count { w -> w.count(Char::isLetter) >= 4 && isUpper(w) }
        if (shouting == 0 && !(isUpper(s) && s.count(Char::isLetter) >= 4)) return s
        return words.joinToString(" ") { w ->
            val letters = w.count(Char::isLetter)
            when {
                !isUpper(w) || w.any(Char::isDigit) -> w
                w.filter(Char::isLetter).lowercase() in acronyms -> w
                letters >= 4 || w.lowercase() in smallWords -> titleCase(w)
                else -> w
            }
        }
    }

    /** All its Latin letters are capitals (other scripts have no case and are left alone). */
    private fun isUpper(w: String): Boolean {
        val latin = w.filter { it.isLetter() && it.code < 0x0250 }
        return latin.isNotEmpty() && latin.none { it.isLowerCase() }
    }

    /** "L'ÉQUIPE" → "L'Équipe", "MARVEL'S" → "Marvel's". */
    private fun titleCase(w: String): String {
        val parts = w.lowercase().split('\'')
        return parts.mapIndexed { i, p -> if (i == 0 || parts[i - 1].length == 1) p.replaceFirstChar(Char::titlecase) else p }.joinToString("'")
    }
}
