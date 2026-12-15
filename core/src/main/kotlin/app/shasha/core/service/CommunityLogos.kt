package app.shasha.core.service

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeToSequence
import java.io.InputStream

/**
 * Sharper channel logos from the iptv-org community database (owner-approved exception to the
 * "no fetched logos" rule, channel logos only). Both lists are several MB, so they are streamed and only
 * the channels the user actually has are kept.
 */
@OptIn(ExperimentalSerializationApi::class)
object CommunityLogos {
    const val CHANNELS_URL = "https://iptv-org.github.io/api/channels.json"
    const val LOGOS_URL = "https://iptv-org.github.io/api/logos.json"

    /** Smaller than this is no better than what playlists ship. */
    const val MIN_WIDTH = 160

    data class Logo(val url: String, val width: Int, val height: Int)

    /** A database channel whose name (or alternative name) matched one of ours. */
    data class Candidate(val id: String, val country: String?)

    @Serializable
    private class ChannelRow(val id: String, val name: String, val alt_names: List<String> = emptyList(), val country: String? = null, val closed: String? = null)

    @Serializable
    private class LogoRow(val channel: String, val feed: String? = null, val in_use: Boolean = true, val width: Int = 0, val height: Int = 0, val format: String? = null, val url: String)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** Key both sides are matched on: the cleaned display name, then [NameNormalizer.channelKey]. */
    fun key(name: String): String = NameNormalizer.channelKey(DisplayNames.channel(name).text)

    /** Streams channels.json and keeps the database channels whose names match [wanted] keys. */
    fun candidates(input: InputStream, wanted: Set<String>): Map<String, List<Candidate>> {
        val out = HashMap<String, MutableList<Candidate>>()
        json.decodeToSequence(input, ChannelRow.serializer(), DecodeSequenceMode.ARRAY_WRAPPED).forEach { c ->
            if (c.closed != null) return@forEach
            (listOf(c.name) + c.alt_names).mapTo(HashSet()) { NameNormalizer.channelKey(it) }.forEach { k ->
                if (k in wanted) out.getOrPut(k) { ArrayList(2) } += Candidate(c.id, c.country)
            }
        }
        return out
    }

    /**
     * Streams logos.json and keeps the best logo for each of [ids]: in use, a format Android decodes
     * without extra libraries (no SVG), main feed first, then the widest.
     */
    fun best(input: InputStream, ids: Set<String>): Map<String, Logo> {
        val out = HashMap<String, Logo>()
        val mainFeed = HashMap<String, Boolean>()
        json.decodeToSequence(input, LogoRow.serializer(), DecodeSequenceMode.ARRAY_WRAPPED).forEach { l ->
            if (l.channel !in ids || !l.in_use || l.width < MIN_WIDTH) return@forEach
            if (l.format?.uppercase() !in setOf("PNG", "JPEG", "JPG", "WEBP", null)) return@forEach
            if (!l.url.startsWith("https://")) return@forEach
            val main = l.feed == null
            val cur = out[l.channel]
            val better = cur == null || (main && mainFeed[l.channel] != true) || (main == mainFeed[l.channel] && l.width > cur.width)
            if (better) { out[l.channel] = Logo(l.url, l.width, l.height); mainFeed[l.channel] = main }
        }
        return out
    }

    /**
     * Picks the database channel for one of ours. One candidate: that one. Several (the same name in
     * many countries): the one in a country the provider's prefix points to, else none (a wrong logo is
     * worse than a soft one).
     */
    fun pick(candidates: List<Candidate>, region: String?): Candidate? {
        if (candidates.size == 1) return candidates[0]
        val countries = countriesFor(region)
        if (countries.isEmpty()) return null
        return candidates.firstOrNull { it.country in countries }
    }

    /** Provider prefixes are countries or languages ("UK", "AR", "KU", "EN"). */
    fun countriesFor(region: String?): Set<String> = when (val r = region?.uppercase()) {
        null -> emptySet()
        "UK" -> setOf("GB")
        "EN" -> setOf("GB", "US", "CA", "AU", "IE")
        "AR" -> setOf("SA", "AE", "EG", "QA", "LB", "KW", "JO", "IQ", "MA", "DZ", "TN", "BH", "OM", "SY", "LY", "PS", "YE", "SD")
        "KU" -> setOf("IQ", "TR", "IR", "SY")
        "FA", "IR" -> setOf("IR")
        "LAT" -> setOf("MX", "AR", "CO", "CL", "PE", "VE")
        else -> if (r.length == 2) setOf(r) else emptySet()
    }
}
