package app.shasha.tv.ui.screens.profiles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.security.PinPolicy
import app.shasha.tv.data.PinRepository
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.ui.screens.onboarding.MAX_PROFILES
import app.shasha.tv.ui.screens.pin.PinFlow
import app.shasha.tv.ui.screens.pin.PinMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface WhoEvent {
    /** The profile is chosen (and unlocked): open its start screen. */
    data class Open(val profile: ProfileEntity) : WhoEvent
    data class Edit(val profileId: Long) : WhoEvent
    data object Add : WhoEvent
    data class Deleted(val name: String) : WhoEvent
}

/** 02-02 Who's watching: pick, unlock (02-04), manage (edit mode), delete. */
@HiltViewModel
class WhoViewModel @Inject constructor(
    private val repo: ProfileRepository,
    private val pins: PinRepository,
    private val session: ProfileSession,
    settings: SettingsRepo,
) : ViewModel() {
    val profiles: StateFlow<List<ProfileEntity>?> = repo.profiles.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val clock: StateFlow<ClockFormat> = settings.settings.map { it.clock }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ClockFormat.AUTO)

    /** Profile that gets focus first: the one picked last time (falls back to the first). */
    val lastId: StateFlow<Long?> = settings.settings.map { it.lastProfileId }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _editMode = MutableStateFlow(false)
    val editMode: StateFlow<Boolean> = _editMode.asStateFlow()

    private val _deleting = MutableStateFlow<ProfileEntity?>(null)
    val deleting: StateFlow<ProfileEntity?> = _deleting.asStateFlow()

    val pin = PinFlow(viewModelScope, pins, session)

    private val _events = Channel<WhoEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val canAdd: Boolean get() = (profiles.value?.size ?: 0) < MAX_PROFILES

    fun toggleEditMode() { _editMode.value = !_editMode.value }
    fun leaveEditMode() { _editMode.value = false }

    fun pick(profile: ProfileEntity) {
        if (_editMode.value) { edit(profile); return }
        viewModelScope.launch {
            when {
                !profile.pinEnabled || session.isUnlocked(profile.id) -> open(profile)
                // Locked during setup, before PINs existed: the first pick chooses it.
                !pins.hasPin(profile.id) -> pin.start(PinMode.Choose(profile.name)) { chosen ->
                    viewModelScope.launch {
                        pins.set(profile.id, chosen)
                        session.unlock(profile.id, System.currentTimeMillis() + PinPolicy.UNLOCK_MS)
                        open(profile)
                    }
                }
                else -> pin.start(PinMode.Unlock(profile)) { viewModelScope.launch { open(profile) } }
            }
        }
    }

    fun add() {
        if (canAdd) _events.trySend(WhoEvent.Add)
    }

    fun edit(profile: ProfileEntity) = guarded(profile) { _events.trySend(WhoEvent.Edit(profile.id)) }

    fun askDelete(profile: ProfileEntity) = guarded(profile) { _deleting.value = profile }

    fun cancelDelete() { _deleting.value = null }

    fun confirmDelete() {
        val p = _deleting.value ?: return
        _deleting.value = null
        viewModelScope.launch {
            if (repo.delete(p)) {
                session.removed(p.id)
                _events.send(WhoEvent.Deleted(p.name))
            }
        }
    }

    suspend fun canDelete(profile: ProfileEntity) = repo.canDelete(profile)

    /** Runs [action] once the profile's own PIN (or the owner's) is entered, if it has one. */
    private fun guarded(profile: ProfileEntity, action: () -> Unit) {
        viewModelScope.launch {
            if (!profile.pinEnabled || !pins.hasPin(profile.id) || session.isUnlocked(profile.id)) { action(); return@launch }
            val owner = repo.all().firstOrNull { it.owner && it.id != profile.id && it.pinEnabled && pins.hasPin(it.id) }
            pin.start(PinMode.Edit(profile, owner?.id)) { action() }
        }
    }

    private suspend fun open(profile: ProfileEntity) {
        session.select(profile)
        _events.send(WhoEvent.Open(profile))
    }
}
