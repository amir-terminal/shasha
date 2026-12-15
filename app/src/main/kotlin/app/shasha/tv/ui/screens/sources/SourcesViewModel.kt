package app.shasha.tv.ui.screens.sources

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceTestResult
import app.shasha.core.model.XtreamCredentials
import app.shasha.tv.R
import app.shasha.tv.data.SourceRepository
import app.shasha.tv.data.SyncCoordinator
import app.shasha.tv.data.db.SourceEntity
import app.shasha.tv.ui.screens.onboarding.TestUi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The four "Add a source" tabs of 07-01, in order. */
enum class AddTab { M3U, XTREAM, EPG, STREMIO }

/** Form state for the add panel. Text only; secrets go to the encrypted store when the source is saved. */
data class AddForm(
    val tab: AddTab = AddTab.M3U,
    val name: String = "",
    val url: String = "",
    val epgUrl: String = "",
    val userAgent: String = "",
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val shiftHours: String = "0",
    val test: TestUi? = null,
    val busy: Boolean = false,
    /** The addon's manifest after Test connection (Stremio tab). */
    val preview: app.shasha.core.model.AddonPreview? = null,
)

/** 07-01 Sources: the list (status, refresh, remove) and the add panel. */
@HiltViewModel
class SourcesViewModel @Inject constructor(
    app: Application,
    private val repo: SourceRepository,
    private val sync: SyncCoordinator,
) : AndroidViewModel(app) {
    private val res = app.resources

    val sources: StateFlow<List<SourceEntity>?> = repo.sources.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val running: StateFlow<Boolean> = sync.running

    private val _form = MutableStateFlow(AddForm(name = defaultName(AddTab.M3U)))
    val form: StateFlow<AddForm> = _form.asStateFlow()

    /** Shown once as a toast, then cleared. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun messageShown() { _message.value = null }

    fun selectTab(tab: AddTab) = _form.update { AddForm(tab = tab, name = defaultName(tab)) }
    fun moveTab(delta: Int) = selectTab(AddTab.entries[(form.value.tab.ordinal + delta).mod(AddTab.entries.size)])
    fun edit(change: (AddForm) -> AddForm) = _form.update { f -> change(f).let { n -> n.copy(test = null, preview = if (n.url == f.url) f.preview else null) } }

    fun defaultName(tab: AddTab): String = res.getString(
        when (tab) {
            AddTab.M3U -> R.string.src_default_m3u
            AddTab.XTREAM -> R.string.src_default_xtream
            AddTab.EPG -> R.string.src_default_epg
            AddTab.STREMIO -> R.string.src_default_addon
        },
    )

    /** The source the form describes, or null when a required field is empty. */
    private fun config(id: String): SourceConfig? {
        val f = form.value
        val name = f.name.trim().ifEmpty { defaultName(f.tab) }
        return when (f.tab) {
            AddTab.M3U -> f.url.trim().takeIf { it.isNotEmpty() }?.let {
                SourceConfig.M3u(id, name, it, f.epgUrl.trim().ifEmpty { null }, f.userAgent.trim().ifEmpty { null })
            }
            AddTab.XTREAM -> if (f.server.isBlank() || f.username.isBlank() || f.password.isEmpty()) null
            else SourceConfig.Xtream(id, name, XtreamCredentials(f.server.trim(), f.username.trim(), f.password))
            AddTab.EPG -> f.url.trim().takeIf { it.isNotEmpty() }?.let {
                SourceConfig.Xmltv(id, name, it, ((f.shiftHours.trim().replace(',', '.').toDoubleOrNull() ?: 0.0) * 60).toInt())
            }
            AddTab.STREMIO -> f.url.trim().takeIf { it.isNotEmpty() }?.let { SourceConfig.StremioAddon(id, name, it) }
        }
    }

    fun test() { run(add = false) }
    fun add() { run(add = true) }

    private fun run(add: Boolean) {
        if (form.value.busy) return
        val config = config(repo.newId()) ?: run {
            _form.update { it.copy(test = TestUi.Failed(res.getString(R.string.ob_fill_fields))) }
            return
        }
        _form.update { it.copy(test = TestUi.Running, busy = true) }
        viewModelScope.launch {
            val result = repo.test(config)
            val shown = describeTest(res, result)
            if (add && result is SourceTestResult.Ok) {
                // Addons are named after their manifest unless the user typed a name.
                val named = if (config is SourceConfig.StremioAddon && form.value.name.trim().let { it.isEmpty() || it == defaultName(AddTab.STREMIO) } && result.summary.addonName != null)
                    SourceConfig.StremioAddon(config.id, result.summary.addonName!!, config.manifestUrl) else config
                repo.save(named)
                sync.start(only = named.id)
                _message.value = res.getString(R.string.src_added, named.name)
                _form.value = AddForm(tab = form.value.tab, name = defaultName(form.value.tab))
            } else {
                _form.update { it.copy(test = shown, busy = false, preview = (result as? SourceTestResult.Ok)?.summary?.addon) }
            }
        }
    }

    fun refresh(id: String) {
        if (sync.running.value) _message.value = res.getString(R.string.src_refresh_busy)
        else sync.start(only = id)
    }

    fun remove(id: String) {
        viewModelScope.launch { repo.remove(id) }
    }
}
