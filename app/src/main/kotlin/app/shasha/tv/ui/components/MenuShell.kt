package app.shasha.tv.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import app.shasha.tv.ui.design.DesignData
import app.shasha.tv.ui.theme.Tokens

/** The profile shown on the rail avatar. Design sample data until the app provides the active profile. */
val LocalRailProfile = androidx.compose.runtime.compositionLocalOf {
    RailProfile(DesignData.PROFILE_NAME, DesignData.PROFILE_INITIAL, Color(DesignData.PROFILE_COLOR))
}

/**
 * Menu screen shell (SCREENS.md › Shell): full-bleed [Backdrop] + collapsing [Rail] + content + [HintBar].
 * Content starts right of the collapsed rail (176 px) and stays above the hint bar.
 * [initialFocus] is requested by the screen itself; the shell restores the last focused child when
 * focus comes back from the rail.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MenuShell(
    active: RailDest,
    @DrawableRes backdrop: Int,
    hints: List<Hint>,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    dim: Float? = null,
    /** Replaces the artwork backdrop (Live TV draws the muted preview video there). */
    background: (@Composable BoxScope.() -> Unit)? = null,
    /** Where content starts; Live TV's panels begin right at the collapsed rail. */
    contentStart: Dp = Tokens.Space.ContentLeft,
    /** Live TV panels run down behind the hint bar. */
    contentBottom: Dp = Tokens.Space.HintBarHeight,
    solidHints: Boolean = true,
    /** Drawn over everything, the rail and hint bar too (a side panel's scrim quiets the whole screen). */
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val contentFocus = remember { FocusRequester() }
    Box(Modifier.fillMaxSize()) {
        if (background != null) background() else Backdrop(backdrop, dim = dim)
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = contentStart, bottom = contentBottom)
                .focusRequester(contentFocus)
                .focusRestorer()
                .focusGroup(),
            content = content,
        )
        HintBar(hints, Modifier.align(Alignment.BottomCenter).padding(start = Tokens.Space.RailCollapsed), solid = solidHints)
        Rail(
            active = active,
            profile = LocalRailProfile.current,
            onSelect = { if (it != active) onNavigate(it) else contentFocus.requestFocus() },
            onProfile = onProfiles,
            contentFocus = contentFocus,
            modifier = Modifier.align(Alignment.TopStart),
        )
        overlay?.invoke(this)
    }
}
