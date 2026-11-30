package app.shasha.tv.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.tv.platform.SettingsRepo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Picks the first screen: Welcome until setup is done, Launch & sync when the data is stale, else Home. */
@HiltViewModel
class StartViewModel @Inject constructor(private val settings: SettingsRepo) : ViewModel() {
    private val _start = MutableStateFlow<Any?>(null)
    val start: StateFlow<Any?> = _start.asStateFlow()

    init {
        viewModelScope.launch {
            val s = settings.current()
            _start.value = startRoute(s.onboardingDone, s.lastSyncMs, System.currentTimeMillis())
        }
    }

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
