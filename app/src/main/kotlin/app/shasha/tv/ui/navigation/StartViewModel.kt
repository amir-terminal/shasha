package app.shasha.tv.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.platform.SettingsRepo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Picks the first screen (Welcome until setup is done, Launch & sync when the data is stale, else Home),
 * decides whether to ask who's watching, and exposes the active profile for the rail avatar.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StartViewModel @Inject constructor(
    private val settings: SettingsRepo,
    private val profiles: ProfileRepository,
    private val session: ProfileSession,
    private val live: app.shasha.tv.data.LiveRepository,
) : ViewModel() {
    private val _start = MutableStateFlow<Any?>(null)
    val start: StateFlow<Any?> = _start.asStateFlow()

    /** Shown in the rail: the profile picked on Who's watching, or the last used one before that. */
    val activeProfile: StateFlow<ProfileEntity?> = session.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            val s = settings.current()
            session.restore()
            _start.value = startRoute(s.onboardingDone, s.lastSyncMs, System.currentTimeMillis())
        }
    }

    /**
     * The profile to open without asking, when "Ask who's watching" is off and the last profile is
     * still there and not locked. Null = show Who's watching.
     */
    suspend fun profileWithoutAsking(): ProfileEntity? {
        val s = settings.current()
        if (s.askWhoIsWatching) return null
        val p = s.lastProfileId?.let { profiles.get(it) } ?: return null
        if (p.pinEnabled && !session.isUnlocked(p.id)) return null
        session.select(p)
        return p
    }

    /** The channel the profile watched last, for the "Last channel" start screen. */
    suspend fun lastChannel(profileId: Long): String? = runCatching { live.recent(profileId, 1).firstOrNull()?.key }.getOrNull()

    fun tourDone() {
        viewModelScope.launch { settings.update { it.copy(tourDone = true) } }
    }

    companion object {
        const val STALE_AFTER_MS = 12 * 60 * 60 * 1000L

        fun startRoute(onboardingDone: Boolean, lastSyncMs: Long?, nowMs: Long): Any = when {
            !onboardingDone -> WelcomeRoute
            lastSyncMs == null || nowMs - lastSyncMs > STALE_AFTER_MS -> LaunchRoute
            else -> HomeRoute
        }
    }
}
