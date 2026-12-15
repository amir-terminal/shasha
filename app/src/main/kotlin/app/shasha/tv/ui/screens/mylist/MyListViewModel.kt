package app.shasha.tv.ui.screens.mylist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.model.SourceKind
import app.shasha.core.service.DisplayNames
import app.shasha.core.service.WatchRules
import app.shasha.tv.data.ContinueItem
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.OnNow
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.TitleRef
import app.shasha.tv.data.WatchRepository
import app.shasha.tv.data.db.FavouriteListEntity
import app.shasha.tv.data.db.FavouriteListItemEntity
import app.shasha.tv.data.db.FavouriteListRow
import app.shasha.tv.data.db.ReminderEntity
import app.shasha.tv.data.db.SavedProgrammeEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.db.WatchlistEntity
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.SettingsRepo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class MyTab { CONTINUE, WATCHLIST, CHANNELS, REMINDERS, HISTORY }

/** One Watchlist card: a title (poster, NEW EP is not known yet) or a programme saved from Catch-up. */
sealed interface ListEntry {
    val key: String
    data class Title(val row: WatchlistEntity, val ref: TitleRef) : ListEntry { override val key get() = "t:" + row.titleKey }
    data class Programme(val row: SavedProgrammeEntity) : ListEntry { override val key get() = "p:" + row.channelKey + row.startMs }
}

/** A favourite channel as My list shows it: position, logo, name and what is on now. */
data class FavouriteChannel(val channel: LiveChannel, val onNow: String?)

enum class HistoryKind { LIVE, VOD, STREMIO, CATCHUP }

/** One History row: when, what, and how to open it again. */
data class HistoryEntry(
    val key: String,
    val atMs: Long,
    val title: String,
    val kind: HistoryKind,
    /** VOD: share watched (null when finished); others: null. */
    val share: Float?,
    val finished: Boolean,
    val sourceKind: SourceKind?,
    val open: HistoryOpen,
)

sealed interface HistoryOpen {
    data class Channel(val key: String) : HistoryOpen
    data class Title(val ref: TitleRef, val season: Int, val episode: Int) : HistoryOpen
    data class Replay(val key: String, val startMs: Long) : HistoryOpen
}

/**
 * My list (03-06), per profile: Continue watching, Watchlist (titles and saved programmes), Favourite
 * channels with named lists and their order, Reminders and History.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MyListViewModel @Inject constructor(
    private val db: ShashaDatabase,
    private val live: LiveRepository,
    private val watch: WatchRepository,
    session: ProfileSession,
    settings: SettingsRepo,
) : ViewModel() {
    private val profileId: StateFlow<Long?> = session.activeId

    val clock: StateFlow<ClockFormat> = settings.settings.map { it.clock }.stateIn(viewModelScope, SharingStarted.Eagerly, ClockFormat.AUTO)

    private val _tab = MutableStateFlow(MyTab.CONTINUE)
    val tab: StateFlow<MyTab> = _tab.asStateFlow()
    fun setTab(t: MyTab) { _tab.value = t; moving.value = null }
    fun moveTab(delta: Int) = setTab(MyTab.entries[(tab.value.ordinal + delta).mod(MyTab.entries.size)])

    /** The result opened last ("c:key"…): focused again on return. */
    var opened: String? = null

    val continueItems: StateFlow<List<ContinueItem>?> = profileId.flatMapLatest { watch.continueWatching(it, CONTINUE_LIMIT) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val watchlist: StateFlow<List<ListEntry>?> = profileId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList())
        else combine(db.myList().watchlist(id), db.replay().saved(id)) { titles, saved ->
            titles.mapNotNull { r -> TitleRef.decode(r.ref)?.let { ListEntry.Title(r, it) } } +
                saved.sortedByDescending { it.addedAtMs }.map { ListEntry.Programme(it) }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // ---- Favourite channels

    val lists: StateFlow<List<FavouriteListRow>> = profileId.flatMapLatest { id -> id?.let { db.myList().lists(it) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The list chip picked; null = All favourites. */
    private val _list = MutableStateFlow<Long?>(null)
    val list: StateFlow<Long?> = _list.asStateFlow()
    fun pickList(id: Long?) { _list.value = id; moving.value = null }

    private val allKeys: StateFlow<List<String>> = profileId.flatMapLatest { id -> id?.let { db.myList().favourites(it) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val favouriteCount: StateFlow<Int> = allKeys.map { it.size }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private val listKeys = combine(_list, profileId) { l, _ -> l }.flatMapLatest { l -> if (l == null) allKeys else db.myList().listItems(l) }

    /** The channel being moved (Hold OK › Move) and the order while it moves. */
    val moving = MutableStateFlow<String?>(null)
    private val movingOrder = MutableStateFlow<List<String>?>(null)

    val channels: StateFlow<List<FavouriteChannel>?> = combine(listKeys, movingOrder) { keys, order -> order ?: keys }
        .mapLatest { keys ->
            val chans = keys.mapNotNull { live.channel(it) }
            val now = runCatching { live.onNow(chans, System.currentTimeMillis()) }.getOrDefault(emptyMap<String, OnNow>())
            chans.map { FavouriteChannel(it, now[it.key]?.title) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Lists each channel is in, for the Hold OK "Add to …" / "Remove from …" options. */
    fun listsOf(key: String) = profileId.value?.let { db.myList().listsOf(it, key) } ?: flowOf(emptyList())

    fun startMove(key: String) {
        movingOrder.value = channels.value?.map { it.channel.key }
        moving.value = key
    }

    /** Moves the picked-up channel by [delta] places (◀▶ one, ▲▼ a row). */
    fun moveBy(delta: Int) {
        val key = moving.value ?: return
        val order = movingOrder.value?.toMutableList() ?: return
        val from = order.indexOf(key).takeIf { it >= 0 } ?: return
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (to == from) return
        order.removeAt(from); order.add(to, key)
        movingOrder.value = order
    }

    fun drop() {
        val order = movingOrder.value
        val id = profileId.value
        val l = _list.value
        moving.value = null
        if (order == null || id == null) { movingOrder.value = null; return }
        viewModelScope.launch {
            if (l == null) db.myList().orderFavourites(id, order) else db.myList().orderList(l, order)
            movingOrder.value = null
        }
    }

    fun removeChannel(key: String) {
        val id = profileId.value ?: return
        val l = _list.value
        viewModelScope.launch { if (l == null) live.setFavourite(id, key, false) else db.myList().removeItem(l, key) }
    }

    fun toggleInList(listId: Long, key: String, on: Boolean) {
        viewModelScope.launch {
            if (on) db.myList().addItem(FavouriteListItemEntity(listId, key, db.myList().nextItemPosition(listId)))
            else db.myList().removeItem(listId, key)
        }
    }

    fun createList(name: String) {
        val id = profileId.value ?: return
        val n = name.trim().take(30).takeIf { it.isNotEmpty() } ?: return
        viewModelScope.launch {
            val listId = db.myList().insertList(FavouriteListEntity(profileId = id, name = n, position = db.myList().nextListPosition(id)))
            _list.value = listId
        }
    }

    fun deleteList(listId: Long) {
        viewModelScope.launch { db.myList().deleteList(listId); if (_list.value == listId) _list.value = null }
    }

    // ---- Reminders

    val reminders: StateFlow<List<ReminderEntity>?> = profileId.flatMapLatest { id -> id?.let { db.replay().reminders(it) } ?: flowOf(emptyList()) }
        .map { list -> list.filter { it.stopMs > System.currentTimeMillis() }.sortedBy { it.startMs } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun removeReminder(r: ReminderEntity) {
        viewModelScope.launch { db.replay().removeReminder(r.profileId, r.channelKey, r.startMs) }
    }

    // ---- History

    val history: StateFlow<List<HistoryEntry>?> = profileId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList())
        else combine(db.myList().channelHistory(id, HISTORY_LIMIT), db.myList().watchHistory(id, HISTORY_LIMIT), db.myList().replayHistory(id, HISTORY_LIMIT)) { ch, vod, rep ->
            Triple(ch, vod, rep)
        }.mapLatest { (ch, vod, rep) ->
            val chans = (ch.map { it.channelKey } + rep.map { it.channelKey }).distinct().mapNotNull { live.channel(it) }.associateBy { it.key }
            val out = ArrayList<HistoryEntry>()
            ch.forEach { h ->
                val c = chans[h.channelKey] ?: return@forEach
                out += HistoryEntry("c:" + h.channelKey, h.watchedAtMs, DisplayNames.channel(c.name).text, HistoryKind.LIVE, null, false, null, HistoryOpen.Channel(c.key))
            }
            vod.forEach { p ->
                val ref = TitleRef.decode(p.ref) ?: return@forEach
                val kind = p.sourceKind?.let { runCatching { SourceKind.valueOf(it) }.getOrNull() }
                val finished = WatchRules.isWatched(p.positionMs, p.durationMs)
                val title = if (p.season != null) "${p.title} S${p.season}·E${p.episode ?: 0}" else p.title
                out += HistoryEntry(
                    "v:" + p.itemKey, p.updatedAtMs, title, if (kind == SourceKind.STREMIO_ADDON) HistoryKind.STREMIO else HistoryKind.VOD,
                    if (finished) null else WatchRules.share(p.positionMs, p.durationMs), finished, kind,
                    HistoryOpen.Title(ref, p.season ?: -1, p.episode ?: -1),
                )
            }
            rep.forEach { r ->
                val c = chans[r.channelKey] ?: return@forEach
                val show = runCatching { live.programmeAt(c, r.startMs) }.getOrNull()?.title
                out += HistoryEntry("r:" + r.channelKey + r.startMs, r.updatedAtMs, listOfNotNull(DisplayNames.channel(c.name).text, show).joinToString(" · "), HistoryKind.CATCHUP, null, false, null, HistoryOpen.Replay(c.key, r.startMs))
            }
            out.sortedByDescending { it.atMs }.take(HISTORY_LIMIT)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun forget(e: HistoryEntry) {
        val id = profileId.value ?: return
        viewModelScope.launch {
            when (val o = e.open) {
                is HistoryOpen.Channel -> db.myList().forgetChannel(id, o.key)
                is HistoryOpen.Title -> db.myList().forgetItem(id, e.key.removePrefix("v:"))
                is HistoryOpen.Replay -> db.myList().forgetReplay(id, o.key, o.startMs)
            }
        }
    }

    // ---- Remove and Clear all

    fun removeContinue(c: ContinueItem) {
        val id = profileId.value ?: return
        viewModelScope.launch { db.myList().dropContinue(id, c.progress.titleKey) }
    }

    fun removeFromWatchlist(e: ListEntry) {
        val id = profileId.value ?: return
        viewModelScope.launch {
            when (e) {
                is ListEntry.Title -> watch.setInList(id, e.ref, null, false)
                is ListEntry.Programme -> db.replay().unsave(id, e.row.channelKey, e.row.startMs)
            }
        }
    }

    /** Clear all on the current tab (after the confirm dialog). */
    fun clearTab() {
        val id = profileId.value ?: return
        val l = _list.value
        viewModelScope.launch {
            when (tab.value) {
                MyTab.CONTINUE -> db.myList().dropAllContinue(id)
                MyTab.WATCHLIST -> { db.myList().clearWatchlist(id); db.myList().clearSaved(id) }
                MyTab.CHANNELS -> if (l == null) { db.live().clearFavourites(id); db.myList().clearAllListItems(id) } else db.myList().clearListItems(l)
                MyTab.REMINDERS -> db.myList().clearReminders(id)
                MyTab.HISTORY -> db.myList().clearHistory(id)
            }
        }
    }

    private companion object {
        const val CONTINUE_LIMIT = 40
        const val HISTORY_LIMIT = 60
    }
}
