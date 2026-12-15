package app.shasha.core.service

import app.shasha.core.model.Channel
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamKind
import app.shasha.core.model.StremioAddon
import app.shasha.core.model.StremioCatalog
import app.shasha.core.model.StremioMetaPreview

/**
 * Stremio TV channels (IPTV addons, DATA_SOURCES › Stremio TV channels): an addon's catalogs of type `tv` or
 * `channel` become Live TV channels of that addon. A catalog lists no links, so each channel keeps one
 * [StreamKind.LOOKUP] stream naming the addon item; the app asks the addon's `stream` resource for the real
 * links when the channel plays, as it does for movies.
 */
object StremioChannels {
    val TYPES = setOf("tv", "channel")

    /**
     * Channels read from one addon at most. Room holds them, not memory, and lists are virtualized: an Xtream
     * source of 16,000+ channels already works on the TV, so this only guards against a runaway addon.
     */
    const val MAX_CHANNELS = 20_000

    /** Pages read from one catalog (or one genre of it) at most. */
    const val MAX_PAGES = 50

    private const val PREFIX = "stremio:"

    /** Catalogs read into Live TV: TV types that need nothing, or only a genre the manifest lists. */
    fun catalogs(addon: StremioAddon): List<StremioCatalog> =
        addon.manifest.catalogs.filter { it.type in TYPES && (CatalogPaging.discoverable(it) || byGenre(it)) }

    /** A catalog that requires a genre (often a country) is read once per genre its manifest lists. */
    fun byGenre(c: StremioCatalog): Boolean {
        val required = c.requiredExtras()
        return "genre" in required && (required - setOf("genre", "skip")).isEmpty() &&
            c.extra.firstOrNull { it.name == "genre" }?.options?.isNotEmpty() == true
    }

    /** The genres to read [c] with: each listed one when it needs a genre, else one pass without. */
    fun genres(c: StremioCatalog): List<String?> =
        if (byGenre(c)) c.extra.first { it.name == "genre" }.options else listOf(null)

    fun lookup(sourceId: String, type: String, id: String, label: String) = StreamCandidate(
        sourceId = sourceId, sourceKind = SourceKind.STREMIO_ADDON, kind = StreamKind.LOOKUP,
        url = "$PREFIX$type:$id", label = label,
    )

    /** The addon item a lookup stream names: (type, id). Ids may hold ':' themselves; types never do. */
    fun ref(s: StreamCandidate): Pair<String, String>? {
        if (s.kind != StreamKind.LOOKUP) return null
        val r = s.url?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX) ?: return null
        val type = r.substringBefore(':', "")
        val id = r.substringAfter(':', "")
        return if (type.isEmpty() || id.isEmpty()) null else type to id
    }

    /**
     * One catalog item as a channel. Its group: the genre it was read with, else its own first genre, else the
     * catalog's name. The catalog's type is used for the lookup (items often leave `type` out).
     */
    fun toChannel(sourceId: String, addonName: String, catalog: StremioCatalog, p: StremioMetaPreview, genre: String?): Channel =
        Channel(
            sourceId = sourceId,
            name = p.name.trim().ifEmpty { p.id },
            streams = listOf(lookup(sourceId, catalog.type, p.id, addonName)),
            logo = p.logo ?: p.poster,
            group = genre ?: p.genres.firstOrNull()?.trim()?.ifEmpty { null } ?: catalog.name,
        )
}
