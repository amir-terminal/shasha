package app.shasha.tv.data

import android.util.Log
import app.shasha.core.service.SearchIndex
import androidx.room.withTransaction
import app.shasha.core.client.IStremioAccountClient
import app.shasha.core.client.StremioAccountAddon
import app.shasha.core.client.StremioAddonClient
import app.shasha.core.client.StremioSession
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StremioAddon
import app.shasha.core.model.StremioCatalog
import app.shasha.core.model.StremioMeta
import app.shasha.core.model.StremioMetaPreview
import app.shasha.core.model.StremioSubtitle
import app.shasha.core.model.VodType
import app.shasha.core.service.CatalogPaging
import app.shasha.core.service.StremioChannels
import app.shasha.core.service.TitleKeys
import app.shasha.tv.data.db.CatalogItemEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.db.VodEntity
import app.shasha.tv.platform.SecretKeys
import app.shasha.tv.platform.SecretStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/** An installed addon with its manifest, in the user's addon order. */
data class InstalledAddon(val sourceId: String, val name: String, val addon: StremioAddon)

/** A catalog chip on Discover ("Cinemeta · Popular"). */
data class CatalogRef(val addon: InstalledAddon, val catalog: StremioCatalog) {
    val id: String get() = "${addon.sourceId}/${catalog.type}/${catalog.id}"
    val vodType: VodType? get() = vodTypeOf(catalog.type)
}

fun vodTypeOf(stremioType: String): VodType? = when (stremioType) {
    "movie" -> VodType.MOVIE
    "series" -> VodType.SERIES
    else -> null
}

fun VodType.stremioType(): String = if (this == VodType.SERIES) "series" else "movie"

/** A subtitle file offered by a subtitles addon. */
data class AddonSubtitle(val addon: InstalledAddon, val order: Int, val subtitle: StremioSubtitle)

/**
 * Stremio addons (DATA_SOURCES › Stremio): manifests, catalogs (first page cached in Room and merged into the
 * library by IMDb id), meta, streams, subtitles, and the account sign-in (VERIFY: unofficial API).
 * Addon links can carry configuration tokens: they stay in SecretStore and are never logged.
 */
@Singleton
class StremioRepository @Inject constructor(
    private val db: ShashaDatabase,
    private val sources: SourceRepository,
    private val secrets: SecretStore,
    http: OkHttpClient,
    private val account: IStremioAccountClient,
) {
    private val client = StremioAddonClient(http)
    private val lock = Mutex()
    private var cached: Pair<List<String>, List<InstalledAddon>>? = null
    private val metas = object : LinkedHashMap<String, StremioMeta?>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, StremioMeta?>?) = size > 40
    }

    /** Enabled addons whose manifest loads, in source order. Manifests are kept in memory. */
    suspend fun addons(): List<InstalledAddon> = lock.withLock {
        val rows = db.sources().all().filter { it.kind == SourceKind.STREMIO_ADDON.name && it.enabled }
            .sortedWith(compareBy({ it.position }, { it.addedAtMs }))
        val ids = rows.map { it.id }
        cached?.takeIf { it.first == ids }?.let { return it.second }
        val results = coroutineScope {
            rows.map { row ->
                async {
                    val url = sources.secretsOf(row.id)?.manifestUrl ?: return@async row to null
                    row to runCatching { withTimeoutOrNull(TIMEOUT_MS) { client.fetchManifest(url) } }
                        .onFailure { Log.w(TAG, "Addon manifest failed: ${it.javaClass.simpleName}") }
                        .getOrNull()
                        ?.let { InstalledAddon(row.id, row.addonName ?: it.manifest.name, it) }
                }
            }.awaitAll()
        }
        // Sources shows whether each addon answers: Failed while its manifest doesn't load, Active again once it does.
        val now = System.currentTimeMillis()
        for ((row, addon) in results) {
            val ok = addon != null
            if (row.lastOk != ok) db.sources().get(row.id)?.let { db.sources().upsert(it.copy(lastOk = ok, lastSyncMs = now, lastError = null)) }
        }
        val loaded = results.mapNotNull { it.second }
        // Only remember a complete answer, so a network blip doesn't hide an addon until restart.
        if (loaded.size == rows.size) cached = ids to loaded
        loaded
    }

    fun invalidate() { cached = null }

    /** Discover chips: catalogs of movies and series that need no search text. */
    suspend fun catalogs(): List<CatalogRef> = addons().flatMap { a ->
        a.addon.manifest.catalogs.filter { vodTypeOf(it.type) != null && CatalogPaging.discoverable(it) }.map { CatalogRef(a, it) }
    }

    /** Search (03-05): catalogs of movies and series that take a search text, grouped by addon. */
    suspend fun searchCatalogs(): Map<InstalledAddon, List<CatalogRef>> = addons().associateWith { a ->
        a.addon.manifest.catalogs.filter { vodTypeOf(it.type) != null && CatalogPaging.searchable(it) }.map { CatalogRef(a, it) }
    }

    /** One catalog's answers for [text]; null when the addon failed or took too long. */
    suspend fun search(ref: CatalogRef, text: String): List<StremioMetaPreview>? = runCatching {
        withTimeoutOrNull(TIMEOUT_MS) { client.catalog(ref.addon.addon, ref.catalog.type, ref.catalog.id, CatalogPaging.searchExtra(text)) }
    }.getOrNull()

    suspend fun cachedPage(ref: CatalogRef): List<StremioMetaPreview> =
        db.catalogs().items(ref.addon.sourceId, ref.catalog.type, ref.catalog.id).map { it.toPreview() }

    /**
     * Loads a page of [ref] from the addon. The first page refreshes the Room cache and the library rows
     * of this addon, so Movies & series and search see these titles too.
     */
    suspend fun fetchPage(ref: CatalogRef, skip: Int): List<StremioMetaPreview> {
        val extra = CatalogPaging.extra(ref.catalog, skip)
        val page = withTimeoutOrNull(TIMEOUT_MS) { client.catalog(ref.addon.addon, ref.catalog.type, ref.catalog.id, extra) } ?: return emptyList()
        if (skip == 0 && page.isNotEmpty()) store(ref, page.take(CatalogPaging.CACHE_LIMIT))
        return page
    }

    private suspend fun store(ref: CatalogRef, items: List<StremioMetaPreview>) {
        val now = System.currentTimeMillis()
        val type = ref.vodType ?: return
        db.withTransaction {
            db.catalogs().clear(ref.addon.sourceId, ref.catalog.type, ref.catalog.id)
            db.catalogs().insertAll(
                items.mapIndexed { i, m ->
                    CatalogItemEntity(
                        sourceId = ref.addon.sourceId, type = ref.catalog.type, catalogId = ref.catalog.id, metaId = m.id,
                        position = i, name = m.name, poster = m.poster, background = m.background, description = m.description,
                        releaseInfo = m.releaseInfo, imdbRating = m.imdbRating, genres = m.genres.joinToString("|"), fetchedAtMs = now,
                    )
                },
            )
        }
        // Stremio titles join the library (merged by IMDb id); this catalog's rows are replaced each time.
        val rows = items.map { it.toVodRow(ref, type) }
        db.withTransaction {
            rows.map { it.itemId }.chunked(500).forEach { db.library().deleteItems(ref.addon.sourceId, type.name, it) }
            db.library().insertItems(rows)
            db.library().recomputePrimaryNow()
        }
    }

    private fun StremioMetaPreview.toVodRow(ref: CatalogRef, type: VodType): VodEntity {
        val year = releaseInfo?.take(4)?.toIntOrNull()
        val imdb = id.takeIf(TitleKeys::isImdb)
        return VodEntity(
            sourceId = ref.addon.sourceId, staged = false, itemId = id, type = type.name, title = name, year = year,
            poster = poster, backdrop = background, genres = genres.joinToString("|"), plot = description,
            rating = imdbRating, imdbId = imdb, tmdbId = null, groupName = ref.catalog.name, streams = "",
            adult = false, language = null, addedAt = null, quality = 0,
            mergeKey = TitleKeys.mergeKey(type, imdb, null, name, year), searchKey = SearchIndex.key(name),
        )
    }

    private fun CatalogItemEntity.toPreview() = StremioMetaPreview(
        id = metaId, type = type, name = name, poster = poster, posterShape = null, background = background, logo = null,
        description = description, releaseInfo = releaseInfo, imdbRating = imdbRating,
        genres = genres.split('|').filter { it.isNotEmpty() },
    )

    /** Meta from the first addon (in addon order) that has it, e.g. Cinemeta. Returns the addon's name too. */
    suspend fun meta(type: VodType, id: String): Pair<String, StremioMeta>? {
        val key = "${type.name}/$id"
        val list = addons()
        synchronized(metas) { if (metas.containsKey(key)) return metas[key]?.let { m -> (metaSource[key] ?: "") to m } }
        for (a in list) {
            if (!a.addon.supports("meta", type.stremioType(), id)) continue
            val m = runCatching { withTimeoutOrNull(TIMEOUT_MS) { client.meta(a.addon, type.stremioType(), id) } }.getOrNull() ?: continue
            synchronized(metas) { metas[key] = m; metaSource[key] = a.name }
            return a.name to m
        }
        synchronized(metas) { metas[key] = null }
        return null
    }

    private val metaSource = HashMap<String, String>()

    /**
     * Streams from every addon that serves [id] (`tt…` or `tt…:season:episode`), asked in parallel, each
     * with its own time limit. Candidates carry the app's source id so ranking follows the addon order.
     */
    suspend fun streams(type: VodType, id: String): List<StreamCandidate> = coroutineScope {
        addons().filter { it.addon.supports("stream", type.stremioType(), id) }.map { a ->
            async {
                runCatching { withTimeoutOrNull(TIMEOUT_MS) { client.streams(a.addon, type.stremioType(), id) } }
                    .getOrNull().orEmpty()
                    .map { it.copy(sourceId = a.sourceId, label = it.label.ifBlank { a.name }) }
            }
        }.awaitAll().flatten()
    }

    /**
     * The links of a Stremio TV channel (core [StremioChannels]): its addon's `stream` resource, asked now, since a
     * catalog lists none. Empty when the addon is off, gone or doesn't answer in time.
     */
    suspend fun channelStreams(lookup: StreamCandidate): List<StreamCandidate> {
        val (type, id) = StremioChannels.ref(lookup) ?: return emptyList()
        val a = addons().firstOrNull { it.sourceId == lookup.sourceId } ?: return emptyList()
        return runCatching { withTimeoutOrNull(TIMEOUT_MS) { client.streams(a.addon, type, id) } }
            .onFailure { Log.w(TAG, "Channel streams failed: ${it.javaClass.simpleName}") }
            .getOrNull().orEmpty()
            .map { it.copy(sourceId = a.sourceId, label = it.label.ifBlank { a.name }) }
    }

    /** Subtitle files for [id] from subtitles addons, in addon order. */
    suspend fun subtitles(type: VodType, id: String, extra: Map<String, String> = emptyMap()): List<AddonSubtitle> = coroutineScope {
        addons().withIndex().filter { it.value.addon.supports("subtitles", type.stremioType(), id) }.map { (i, a) ->
            async {
                runCatching { withTimeoutOrNull(TIMEOUT_MS) { client.subtitles(a.addon, type.stremioType(), id, extra) } }
                    .getOrNull().orEmpty().map { AddonSubtitle(a, i, it) }
            }
        }.awaitAll().flatten()
    }

    // ---- account (02-05)

    private var session: StremioSession? = null

    /** Signs in and returns the addons in the account. The password is never stored. */
    suspend fun signIn(email: String, password: String): List<StremioAccountAddon> {
        val s = account.login(email, password)
        val addons = account.addonCollection(s)
        session = s
        secrets.put(SecretKeys.STREMIO_AUTH, s.authKey)
        secrets.put(SecretKeys.STREMIO_EMAIL, email)
        return addons
    }

    /** The signed-in account's email, if any. */
    suspend fun accountEmail(): String? = secrets.get(SecretKeys.STREMIO_AUTH)?.let { secrets.get(SecretKeys.STREMIO_EMAIL) ?: "" }

    /** The addon collection of the saved account (after a restart). */
    suspend fun accountAddons(): List<StremioAccountAddon> {
        val s = session ?: secrets.get(SecretKeys.STREMIO_AUTH)?.let { StremioSession(it, secrets.get(SecretKeys.STREMIO_EMAIL)) } ?: return emptyList()
        return account.addonCollection(s)
    }

    suspend fun signOut() {
        session = null
        secrets.remove(SecretKeys.STREMIO_AUTH)
        secrets.remove(SecretKeys.STREMIO_EMAIL)
    }

    /** Manifest links of addons already installed, to mark them in the checklist. */
    suspend fun installedManifests(): Set<String> =
        db.sources().all().filter { it.kind == SourceKind.STREMIO_ADDON.name }
            .mapNotNull { sources.secretsOf(it.id)?.manifestUrl?.let(StremioAddonClient::normalizeManifestUrl) }.toSet()

    /** "Install N addons": adds each picked addon as a source (already installed ones are skipped). */
    suspend fun install(picked: List<StremioAccountAddon>, fallbackName: String): Int {
        val have = installedManifests()
        var added = 0
        for (a in picked) {
            if (StremioAddonClient.normalizeManifestUrl(a.manifestUrl) in have) continue
            sources.save(SourceConfig.StremioAddon(sources.newId(), a.name ?: fallbackName, a.manifestUrl))
            added++
        }
        invalidate()
        return added
    }

    private companion object {
        const val TAG = "StremioRepository"
        const val TIMEOUT_MS = 12_000L
    }
}
