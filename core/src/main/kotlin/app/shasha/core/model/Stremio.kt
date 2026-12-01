package app.shasha.core.model

/** A resource an addon declares: either a plain name (uses manifest-level types/prefixes) or an object. */
data class StremioResource(val name: String, val types: List<String>?, val idPrefixes: List<String>?)

data class StremioCatalogExtra(val name: String, val isRequired: Boolean, val options: List<String>)

data class StremioCatalog(val type: String, val id: String, val name: String, val extra: List<StremioCatalogExtra>) {
    fun supportsExtra(name: String): Boolean = extra.any { it.name == name }

    /** Required extras other than the given ones block the catalog from appearing on Discover. */
    fun requiredExtras(): List<String> = extra.filter { it.isRequired }.map { it.name }
}

data class StremioManifest(
    val id: String,
    val version: String,
    val name: String,
    val description: String?,
    val logo: String?,
    val types: List<String>,
    val resources: List<StremioResource>,
    val catalogs: List<StremioCatalog>,
    val idPrefixes: List<String>?,
    val configurationRequired: Boolean,
)

/** An installed addon: where it lives and what it declares. */
data class StremioAddon(val manifestUrl: String, val baseUrl: String, val manifest: StremioManifest) {

    /**
     * Only call an addon for a resource/type/id it declares.
     * For "catalog", the catalog list decides (pass the catalog id as [id]).
     */
    fun supports(resource: String, type: String, id: String): Boolean {
        if (resource == "catalog") return manifest.catalogs.any { it.type == type && it.id == id }
        val res = manifest.resources.firstOrNull { it.name == resource } ?: return false
        val types = res.types ?: manifest.types
        if (type !in types) return false
        val prefixes = res.idPrefixes ?: manifest.idPrefixes
        return prefixes.isNullOrEmpty() || prefixes.any { id.startsWith(it) }
    }
}

data class StremioMetaPreview(
    val id: String,
    val type: String,
    val name: String,
    val poster: String?,
    val posterShape: String?,
    val background: String?,
    val logo: String?,
    val description: String?,
    val releaseInfo: String?,
    val imdbRating: String?,
    val genres: List<String>,
)

data class StremioVideo(
    val id: String,
    val title: String,
    val season: Int?,
    val episode: Int?,
    val released: String?,
    val thumbnail: String?,
    val overview: String?,
)

data class StremioMeta(
    val preview: StremioMetaPreview,
    val runtime: String?,
    val year: Int?,
    val cast: List<String>,
    val director: List<String>,
    val videos: List<StremioVideo>,
    /** YouTube id of the first trailer (`trailers[].source` or `trailerStreams[].ytId`). */
    val trailer: String? = null,
)

data class StremioSubtitle(val id: String, val url: String, val lang: String)
