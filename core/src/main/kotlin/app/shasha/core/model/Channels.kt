package app.shasha.core.model

/** Catch-up / archive capability of a live channel. */
data class CatchupInfo(
    /** M3U `catchup` mode (default, append, shift, flussonic, xc…) or "xtream". */
    val mode: String,
    val days: Int,
    /** M3U `catchup-source` template, if any. */
    val source: String? = null,
)

/** A live channel from one source. Duplicates across sources are combined by `DuplicateMerger`. */
data class Channel(
    val sourceId: String,
    val name: String,
    val streams: List<StreamCandidate>,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val logo: String? = null,
    val number: Int? = null,
    val group: String? = null,
    val catchup: CatchupInfo? = null,
    /** Guide time shift in hours (M3U `tvg-shift`). */
    val tvgShiftHours: Double? = null,
)

/** A channel as listed in an XMLTV guide. */
data class EpgChannel(
    val id: String,
    val displayNames: List<String>,
    val icon: String? = null,
)

/** Season/episode, 1-based. */
data class EpisodeNumber(val season: Int?, val episode: Int?)

/** One programme from an XMLTV guide or Xtream EPG. Times are epoch milliseconds (UTC). */
data class Programme(
    val channelId: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val subTitle: String? = null,
    val description: String? = null,
    val categories: List<String> = emptyList(),
    val episode: EpisodeNumber? = null,
    val icon: String? = null,
    val language: String? = null,
    /** Xtream `has_archive`; null when unknown. */
    val hasArchive: Boolean? = null,
)

/** Movie or series from Xtream, M3U or Stremio. */
enum class VodType { MOVIE, SERIES }

data class VodItem(
    val sourceId: String,
    val sourceKind: SourceKind,
    /** Id inside its source (Xtream stream/series id, Stremio meta id, M3U url hash). */
    val id: String,
    val type: VodType,
    val title: String,
    val year: Int? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val genres: List<String> = emptyList(),
    val plot: String? = null,
    val rating: String? = null,
    val imdbId: String? = null,
    val tmdbId: String? = null,
    val group: String? = null,
    /** Direct streams known up front (Xtream movies, M3U VOD). Series streams are per episode. */
    val streams: List<StreamCandidate> = emptyList(),
    /** When the provider added it (Xtream `added`, series `last_modified`); drives "Recently added" and NEW. */
    val addedAtMs: Long? = null,
)
