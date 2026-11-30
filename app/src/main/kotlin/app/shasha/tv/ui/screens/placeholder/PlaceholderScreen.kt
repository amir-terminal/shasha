package app.shasha.tv.ui.screens.placeholder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import app.shasha.tv.BuildConfig
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.navigation.milestone
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaType

/** Stand-in for a rail destination until its milestone: real shell (backdrop, rail, hint bar), title and one action. */
@Composable
fun PlaceholderScreen(
    dest: RailDest,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onStyleGuide: () -> Unit,
    onNotReady: () -> Unit,
) {
    val first = remember { FocusRequester() }
    val utility = dest == RailDest.Sources || dest == RailDest.Settings
    MenuShell(
        active = dest,
        backdrop = PlaceholderArt.backdropFor(dest.name),
        dim = if (utility) .84f else null,
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.hint_select)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Pill(stringResource(R.string.key_hold_ok)), stringResource(R.string.hint_options)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
    ) {
        Column(Modifier.padding(top = 27.dp, end = 48.dp).widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(dest.label), color = ShashaColors.TextPrimary, style = ShashaType.ScreenTitle)
            Text(stringResource(R.string.placeholder_body, dest.milestone), color = ShashaColors.TextSecondary, style = ShashaType.Body)
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShashaButton(stringResource(R.string.nav_switch_profile), onProfiles, Modifier.focusRequester(first), kind = ButtonKind.Primary)
                if (BuildConfig.DEBUG) ShashaButton(stringResource(R.string.nav_style_guide), onStyleGuide)
                else ShashaButton(stringResource(R.string.hint_options), onNotReady)
            }
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}

/** Who's watching (milestone 4) until profiles exist. Back returns to the page. */
@Composable
fun ProfilesPlaceholder(onBack: () -> Unit) {
    val first = remember { FocusRequester() }
    Column(Modifier.padding(start = 88.dp, top = 54.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.placeholder_profiles), color = ShashaColors.TextPrimary, style = ShashaType.ScreenTitle)
        Text(stringResource(R.string.placeholder_body, 4), color = ShashaColors.TextSecondary, style = ShashaType.Body)
        ShashaButton(stringResource(R.string.hint_back), onBack, Modifier.focusRequester(first), kind = ButtonKind.Primary)
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}
