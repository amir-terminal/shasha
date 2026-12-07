package app.shasha.tv.ui.screens.profiles

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.shasha.core.service.AgeLimit
import app.shasha.core.service.Interest
import app.shasha.tv.R
import app.shasha.tv.data.KIDS_GROUP
import app.shasha.tv.data.PinRepository
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.db.StartScreen
import app.shasha.tv.ui.components.ProfileColors
import app.shasha.tv.ui.navigation.ProfileEditRoute
import app.shasha.tv.ui.screens.pin.PinFlow
import app.shasha.tv.ui.screens.pin.PinMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.shasha.core.sports.SportsFeed
import app.shasha.core.sports.TeamDirectory
import app.shasha.tv.ui.screens.teams.TeamPicker
import app.shasha.tv.ui.screens.teams.FollowPicker
import app.shasha.tv.data.db.FollowedTeamEntity
import app.shasha.tv.platform.SettingsRepo
import javax.inject.Inject

/** What the Edit profile form holds. The new PIN (if one was chosen) stays in memory until Save. */
data class ProfileDraft(
    val name: String,
    val colorIndex: Int,
    val pinEnabled: Boolean,
    val language: String?,
    val kids: Boolean,
    val ageLimit: AgeLimit,
    val start: StartScreen,
    val group: String?,
    /** What this profile watches most, in order (up to 3). */
    val interests: List<Interest> = emptyList(),
    val homeSuggest: Boolean = true,
)

sealed interface EditEvent {
    data object Saved : EditEvent
    data class Deleted(val name: String) : EditEvent
    data class Message(val text: String) : EditEvent
    /** A new profile is saved with no interests yet: show "What do you watch most?" first. */
    data object AskInterests : EditEvent
}

/** 02-03 Edit profile, and Add profile when the route's id is 0. */
@HiltViewModel
class EditProfileViewModel @Inject constructor(
    app: Application,
    handle: SavedStateHandle,
    private val repo: ProfileRepository,
    private val pins: PinRepository,
    private val session: ProfileSession,
    private val db: ShashaDatabase,
    private val settings: SettingsRepo,
    sportsFeed: SportsFeed,
    teamDirectory: TeamDirectory,
) : AndroidViewModel(app) {
    private val res = app.resources
    private val profileId = handle.toRoute<ProfileEditRoute>().profileId
    val isNew = profileId == 0L

    private var original: ProfileEntity? = null
    private var initialDraft: ProfileDraft? = null
    private var pendingPin: String? = null
    private var hadPin = false

    private val _draft = MutableStateFlow<ProfileDraft?>(null)
    val draft: StateFlow<ProfileDraft?> = _draft.asStateFlow()

    private val _groups = MutableStateFlow<List<String>>(emptyList())
    val groups: StateFlow<List<String>> = _groups.asStateFlow()

    private val _owner = MutableStateFlow(false)
    /** The owner can't be deleted or become a kids profile. */
    val isOwner: StateFlow<Boolean> = _owner.asStateFlow()

    private val _canDelete = MutableStateFlow(false)
    val canDelete: StateFlow<Boolean> = _canDelete.asStateFlow()

    private val _confirmDelete = MutableStateFlow(false)
    val confirmDelete: StateFlow<Boolean> = _confirmDelete.asStateFlow()

    val pin = PinFlow(viewModelScope, pins, session)

    private val _followsTeams = MutableStateFlow(false)
    /** The profile already follows a team (Sports picked → no "choose your teams" line). */
    val followsTeams: StateFlow<Boolean> = _followsTeams.asStateFlow()

    private var region: String? = null

    /** Edit profile › Teams you follow (saved profiles only); saved when the teams screen closes. */
    val teams = TeamPicker(viewModelScope, sportsFeed, teamDirectory) { region }
    val follows = FollowPicker(teams) { region }
    private val _followed = MutableStateFlow<List<String>>(emptyList())
    /** Names of the followed teams, for the row. */
    val followed: StateFlow<List<String>> = _followed.asStateFlow()

    fun openTeams() {
        val p = original ?: return
        viewModelScope.launch {
            region = settings.current().region
            follows.start(db.teams().competitionsOf(p.id), db.teams().of(p.id))
        }
    }

    fun closeTeams() {
        val p = original ?: return
        val teamRows = follows.teamRows(p.id)
        val competitionRows = follows.competitionRows(p.id)
        viewModelScope.launch {
            db.teams().replaceFollows(p.id, teamRows, competitionRows)
            _followed.value = competitionRows.map { it.name } + teamRows.map { it.name }
            _followsTeams.value = teamRows.isNotEmpty() || competitionRows.isNotEmpty()
        }
    }

    private val _events = Channel<EditEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            val all = repo.all()
            val p = if (isNew) null else repo.get(profileId)
            original = p
            hadPin = p != null && pins.hasPin(p.id)
            _owner.value = p?.owner == true
            _canDelete.value = p != null && repo.canDelete(p)
            val d = p?.let {
                ProfileDraft(it.name, it.colorIndex, it.pinEnabled, it.language, it.kids, it.age(), if (it.start == StartScreen.KIDS_CHANNELS) StartScreen.CHANNEL_GROUP else it.start, it.channelGroup, Interest.decode(it.interests), it.homeSuggest)
            } ?: ProfileDraft(
                name = res.getString(R.string.pe_name_new, all.size + 1),
                colorIndex = all.size % ProfileColors.size,
                pinEnabled = false, language = null, kids = false, ageLimit = AgeLimit.AGE_12,
                start = StartScreen.HOME, group = null,
            )
            initialDraft = d
            _draft.value = d
            _groups.value = runCatching { db.channels().groups() }.getOrDefault(emptyList())
            val followedNow = p?.let { db.teams().of(it.id) }.orEmpty()
            _followsTeams.value = followedNow.isNotEmpty()
            _followed.value = p?.let { db.teams().competitionsOf(it.id) }.orEmpty().map { it.name } + followedNow.map { it.name }
        }
    }

    val dirty: Boolean get() = _draft.value != initialDraft || pendingPin != null

    fun edit(change: (ProfileDraft) -> ProfileDraft) = _draft.update { it?.let(change) }

    fun setName(name: String) = edit { it.copy(name = name.take(MAX_NAME)) }
    fun setColor(i: Int) = edit { it.copy(colorIndex = i) }
    fun setLanguage(tag: String?) = edit { it.copy(language = tag) }
    fun setAge(limit: AgeLimit) = edit { it.copy(ageLimit = limit) }
    fun setGroup(group: String) = edit { it.copy(group = group) }
    /** One kind of Home: picking one replaces the other. */
    fun toggleInterest(i: Interest) = edit { it.copy(interests = listOf(i)) }
    fun toggleSuggest() = edit { it.copy(homeSuggest = !it.homeSuggest) }

    /** A new profile is asked once; Skip or Continue both end the step. */
    private var interestsAsked = false
    /** [skip]: the step was skipped, so picks made in it are dropped. */
    fun interestsDone(save: Boolean, skip: Boolean = false) {
        interestsAsked = true
        if (skip) edit { it.copy(interests = emptyList()) }
        if (save) save()
    }

    private var saving = false

    fun setStart(start: StartScreen) = edit {
        it.copy(start = start, group = if (start == StartScreen.CHANNEL_GROUP) it.group ?: _groups.value.firstOrNull() ?: KIDS_GROUP else it.group)
    }

    /** On: choose a PIN now (saved with the profile). Off: the PIN is removed on Save. */
    fun togglePin() {
        val d = _draft.value ?: return
        if (d.pinEnabled) {
            pendingPin = null
            edit { it.copy(pinEnabled = false) }
        } else {
            pin.start(PinMode.Choose(d.name.ifBlank { res.getString(R.string.pe_name) })) { chosen ->
                pendingPin = chosen
                edit { it.copy(pinEnabled = true) }
            }
        }
    }

    /** Turning kids limits off needs the owner's PIN (when the owner has one), so a child can't do it. */
    fun toggleKids() {
        val d = _draft.value ?: return
        if (_owner.value) return
        if (!d.kids) { edit { it.copy(kids = true) }; return }
        viewModelScope.launch {
            val owner = repo.all().firstOrNull { it.owner && it.pinEnabled && pins.hasPin(it.id) }
            if (owner == null) edit { it.copy(kids = false) }
            else pin.start(PinMode.Owner(owner)) { edit { it.copy(kids = false) } }
        }
    }

    fun save() {
        val d = _draft.value ?: return
        val name = d.name.trim()
        if (name.isEmpty()) { _events.trySend(EditEvent.Message(res.getString(R.string.pe_name_needed))); return }
        if (isNew && !interestsAsked && d.interests.isEmpty() && !d.kids) { _events.trySend(EditEvent.AskInterests); return }
        if (saving) return // a second OK while saving would add the profile twice
        saving = true
        viewModelScope.launch {
            val base = original ?: ProfileEntity(name = name, colorIndex = 0, kids = false, startScreen = StartScreen.HOME.name, pinEnabled = false, position = 0, createdAtMs = 0)
            val id = repo.save(
                base.copy(
                    name = name, colorIndex = d.colorIndex, kids = d.kids && !base.owner, pinEnabled = d.pinEnabled,
                    language = d.language, ageLimit = d.ageLimit.name, startScreen = d.start.name,
                    channelGroup = if (d.start == StartScreen.CHANNEL_GROUP) d.group else null,
                    interests = Interest.encode(d.interests).ifEmpty { null }, homeSuggest = d.homeSuggest,
                ),
            )
            when {
                pendingPin != null -> pins.set(id, pendingPin!!)
                !d.pinEnabled && hadPin -> pins.clear(id)
            }
            pendingPin = null
            if (!isNew) saving = false // a new profile stays locked: the screen closes on Saved
            _events.send(EditEvent.Saved)
        }
    }

    fun askDelete() { if (_canDelete.value) _confirmDelete.value = true }
    fun cancelDelete() { _confirmDelete.value = false }

    fun delete() {
        val p = original ?: return
        _confirmDelete.value = false
        viewModelScope.launch {
            if (repo.delete(p)) {
                session.removed(p.id)
                _events.send(EditEvent.Deleted(p.name))
            }
            else _events.send(EditEvent.Message(res.getString(if (p.owner) R.string.pe_cant_delete_owner else R.string.pe_cant_delete_last)))
        }
    }

    private companion object {
        const val MAX_NAME = 20
    }
}
