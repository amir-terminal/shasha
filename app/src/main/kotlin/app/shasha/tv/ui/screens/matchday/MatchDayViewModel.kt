package app.shasha.tv.ui.screens.matchday

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.sports.MatchDaySettings
import app.shasha.core.sports.SwitchTrigger
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveSession
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.playback.MatchDayEngine
import app.shasha.tv.playback.PlayerController
import app.shasha.tv.ui.screens.vod.GameItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 6.14 Match day: the engine's list and log, and the settings it switches by. */
@HiltViewModel
class MatchDayViewModel @Inject constructor(
    val engine: MatchDayEngine,
    private val settingsRepo: SettingsRepo,
    private val liveSession: LiveSession,
    val player: PlayerController,
) : ViewModel() {
    val settings: StateFlow<MatchDaySettings> = settingsRepo.settings.map { it.matchDay }.stateIn(viewModelScope, SharingStarted.Eagerly, MatchDaySettings())
    val clock = settingsRepo.settings.map { it.clock }.stateIn(viewModelScope, SharingStarted.Eagerly, app.shasha.tv.platform.ClockFormat.AUTO)

    init { engine.screenShown() }

    override fun onCleared() { engine.screenHidden() }

    fun toggleAuto() = viewModelScope.launch { settingsRepo.update { it.copy(matchDayAutoSwitch = !it.matchDayAutoSwitch) } }

    fun toggle(t: SwitchTrigger) = viewModelScope.launch {
        settingsRepo.update { s ->
            val now = s.matchDay.triggers
            s.copy(matchDayTriggers = (if (t in now) now - t else now + t).mapTo(HashSet()) { it.name })
        }
    }

    /** OK on a game: its best channel, with the game's channels to zap through; null when none shows it. */
    fun watch(item: GameItem): LiveChannel? {
        val channel = engine.watch(item) ?: return null
        liveSession.list = item.channels.map { it.channel }
        liveSession.listGroup = LiveGroup.Named(item.game.home.name + " – " + item.game.away.name)
        liveSession.focusKey = channel.key
        return channel
    }
}
