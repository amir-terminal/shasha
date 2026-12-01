package app.shasha.tv.ui.screens.stremio

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.client.SourceException
import app.shasha.core.client.StremioAccountAddon
import app.shasha.core.client.StremioAddonClient
import app.shasha.core.security.Redactor
import app.shasha.tv.R
import app.shasha.tv.data.StremioRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** An addon in the account, with whether it is already on this TV and whether to install it. */
data class AccountAddon(val addon: StremioAccountAddon, val installed: Boolean, val picked: Boolean) {
    /** Only the host: addon links often carry personal configuration or keys in the path. */
    val host: String get() = runCatching { java.net.URI(addon.manifestUrl).host }.getOrNull().orEmpty()
}

data class StremioLoginUi(
    val checking: Boolean = true,
    /** Signed-in account, or null on the sign-in form. */
    val email: String? = null,
    val formEmail: String = "",
    val password: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val addonsLoading: Boolean = false,
    val addons: List<AccountAddon> = emptyList(),
    val installing: Boolean = false,
) {
    val pickedCount: Int get() = addons.count { it.picked && !it.installed }
}

sealed interface StremioLoginEvent {
    data class Installed(val count: Int) : StremioLoginEvent
}

/** 02-05 Stremio sign-in (email; the link-code card stays off) and "Install N addons". */
@HiltViewModel
class StremioLoginViewModel @Inject constructor(
    private val stremio: StremioRepository,
    private val app: Application,
) : ViewModel() {
    private val _state = MutableStateFlow(StremioLoginUi())
    val state: StateFlow<StremioLoginUi> = _state.asStateFlow()
    private val _events = Channel<StremioLoginEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            val email = runCatching { stremio.accountEmail() }.getOrNull()
            _state.update { it.copy(checking = false, email = email) }
            if (email != null) loadAddons { stremio.accountAddons() }
        }
    }

    fun edit(change: (StremioLoginUi) -> StremioLoginUi) = _state.update { change(it).copy(error = null) }

    fun signIn() {
        val s = _state.value
        val email = s.formEmail.trim()
        if (email.isEmpty() || s.password.isEmpty()) { _state.update { it.copy(error = app.getString(R.string.ob_fill_fields)) }; return }
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            runCatching { stremio.signIn(email, s.password) }
                .onSuccess { list ->
                    _state.update { it.copy(busy = false, email = email, password = "") }
                    loadAddons { list }
                }
                .onFailure { e ->
                    val msg = when (e) {
                        is SourceException.AuthFailed -> app.getString(R.string.ob_stremio_wrong)
                        is SourceException.Network -> app.getString(R.string.ob_test_unreachable)
                        else -> app.getString(R.string.ob_stremio_failed, Redactor.redact(e.message.orEmpty(), listOf(email, s.password)))
                    }
                    _state.update { it.copy(busy = false, error = msg, password = "") }
                }
        }
    }

    private suspend fun loadAddons(fetch: suspend () -> List<StremioAccountAddon>) {
        _state.update { it.copy(addonsLoading = true) }
        val list = runCatching { fetch() }.getOrNull()
        val have = runCatching { stremio.installedManifests() }.getOrDefault(emptySet())
        _state.update { s ->
            s.copy(
                addonsLoading = false,
                error = if (list == null) app.getString(R.string.stremio_addons_failed) else null,
                addons = list.orEmpty().map { a ->
                    val installed = StremioAddonClient.normalizeManifestUrl(a.manifestUrl) in have
                    AccountAddon(a, installed, picked = !installed)
                },
            )
        }
    }

    fun toggle(index: Int) = _state.update { s ->
        s.copy(addons = s.addons.mapIndexed { i, a -> if (i == index && !a.installed) a.copy(picked = !a.picked) else a })
    }

    fun install() {
        val picked = _state.value.addons.filter { it.picked && !it.installed }.map { it.addon }
        if (picked.isEmpty()) return
        _state.update { it.copy(installing = true) }
        viewModelScope.launch {
            val n = runCatching { stremio.install(picked, app.getString(R.string.ob_stremio_addon)) }.getOrDefault(0)
            _state.update { it.copy(installing = false) }
            _events.send(StremioLoginEvent.Installed(n))
        }
    }

    /** "Use a different account": forgets the sign-in token (installed addons stay). */
    fun signOut() {
        viewModelScope.launch {
            stremio.signOut()
            _state.update { StremioLoginUi(checking = false) }
        }
    }
}
