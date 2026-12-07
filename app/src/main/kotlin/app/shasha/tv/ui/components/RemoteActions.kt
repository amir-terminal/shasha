package app.shasha.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.RemoteAction

/**
 * One entry of the options menu (Hold OK). An option with a [colorKey] is also triggered by that
 * colour key and drawn with its square in the menu, so every colour-key action is reachable with
 * OK/Back/D-pad only.
 */
data class RemoteOption(
    val label: String,
    val colorKey: ColorKey? = null,
    val enabled: Boolean = true,
    /** When this is the only option, Hold OK runs it straight away (Edit profile: Hold OK = Save). */
    val direct: Boolean = false,
    val onSelect: () -> Unit,
)

/**
 * Collects what the current screen and the focused item offer, and routes [RemoteAction]s to them.
 * The topmost registered scope (last composed: an overlay over a page) wins.
 */
@Stable
class RemoteActionHost {
    internal class Scope(var options: () -> List<RemoteOption>, var onAction: (RemoteAction) -> Boolean)

    private val scopes = mutableStateListOf<Scope>()
    private var focusedItem: Any? = null
    private var focusedOptions: List<RemoteOption> = emptyList()

    /** Options shown in the menu, or null when it is closed. */
    var menu by mutableStateOf<List<RemoteOption>?>(null)
        private set

    internal fun register(scope: Scope) { scopes += scope }
    internal fun unregister(scope: Scope) { scopes -= scope }

    internal fun setFocusedItem(owner: Any, options: List<RemoteOption>?) {
        if (options != null) {
            focusedItem = owner
            focusedOptions = options
        } else if (focusedItem === owner) {
            focusedItem = null
            focusedOptions = emptyList()
        }
    }

    /** Item options first, then the screen's; an item's colour action replaces the screen's for that key. */
    fun currentOptions(): List<RemoteOption> {
        val item = focusedOptions.filter { it.enabled }
        val taken = item.mapNotNull { it.colorKey }.toSet()
        val screen = scopes.lastOrNull()?.options?.invoke().orEmpty()
            .filter { it.enabled && (it.colorKey == null || it.colorKey !in taken) }
        return item + screen
    }

    /** Keys no screen handled (the GUIDE key opens the TV guide from anywhere). */
    var onUnhandled: (RemoteAction) -> Boolean = { false }

    /** Called just before the menu takes focus, so the page can save its focused child. */
    var onMenuOpening: () -> Unit = {}

    fun openMenu(): Boolean {
        if (menu != null) return true
        val options = currentOptions()
        if (options.isEmpty()) return false
        options.singleOrNull()?.takeIf { it.direct }?.let { it.onSelect(); return true }
        onMenuOpening()
        menu = options
        return true
    }

    fun closeMenu() { menu = null }

    /** Returns true when someone handled [action]. */
    fun dispatch(action: RemoteAction): Boolean {
        if (action == RemoteAction.Options) return openMenu()
        if (menu != null) return true // keys other than D-pad/OK/Back are ignored while the menu is open
        if (action is RemoteAction.Color) {
            currentOptions().firstOrNull { it.colorKey == action.key }?.let { it.onSelect(); return true }
        }
        if (scopes.lastOrNull()?.onAction?.invoke(action) == true) return true
        return onUnhandled(action)
    }
}

val LocalRemoteActions = staticCompositionLocalOf<RemoteActionHost> { error("No RemoteActionHost") }

/**
 * Declares what this screen (or overlay) offers: [options] for the options menu and colour keys,
 * [onAction] for CH ±, tabs, digits, media keys and the rest. Return true when handled.
 */
@Composable
fun RemoteActions(
    options: List<RemoteOption> = emptyList(),
    onAction: (RemoteAction) -> Boolean = { false },
) {
    val host = LocalRemoteActions.current
    val currentOptions by rememberUpdatedState(options)
    val currentOnAction by rememberUpdatedState(onAction)
    val scope = remember { RemoteActionHost.Scope({ currentOptions }, { currentOnAction(it) }) }
    DisposableEffect(host) {
        host.register(scope)
        onDispose { host.unregister(scope) }
    }
}

/** Options for this item while it has focus (Hold OK menu and colour keys). */
fun Modifier.remoteOptions(options: List<RemoteOption>): Modifier = composed {
    val host = LocalRemoteActions.current
    val owner = remember { Any() }
    val current by rememberUpdatedState(options)
    var focused by remember { mutableStateOf(false) }
    DisposableEffect(host) { onDispose { host.setFocusedItem(owner, null) } }
    // The item can change while it keeps focus (followed → its menu gains modes): hand the menu the new list.
    androidx.compose.runtime.SideEffect { if (focused) host.setFocusedItem(owner, options) }
    onFocusChanged {
        focused = it.isFocused
        host.setFocusedItem(owner, if (it.isFocused) current else null)
    }
}
