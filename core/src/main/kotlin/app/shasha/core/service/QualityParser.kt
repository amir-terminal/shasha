package app.shasha.core.service

import app.shasha.core.model.Quality

/** Reads a [Quality] from free text such as stream names, titles and filenames. */
object QualityParser {
    private val uhd = Regex("""(?i)(?<![a-z0-9])(2160p|4k|uhd)(?![a-z0-9])""")
    private val fhd = Regex("""(?i)(?<![a-z0-9])(1080[pi]?|fhd|full\s?hd)(?![a-z0-9])""")
    private val hd = Regex("""(?i)(?<![a-z0-9])(720p?|hd)(?![a-z0-9])""")
    private val sd = Regex("""(?i)(?<![a-z0-9])(576p|480p|360p|240p|sd)(?![a-z0-9])""")

    fun parse(vararg texts: String?): Quality {
        val text = texts.filterNotNull().joinToString(" ")
        return when {
            text.isBlank() -> Quality.UNKNOWN
            uhd.containsMatchIn(text) -> Quality.UHD_4K
            fhd.containsMatchIn(text) -> Quality.FHD_1080
            hd.containsMatchIn(text) -> Quality.HD_720
            sd.containsMatchIn(text) -> Quality.SD
            else -> Quality.UNKNOWN
        }
    }
}
