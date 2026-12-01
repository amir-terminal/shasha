package app.shasha.tv.ui.screens.stremio

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.onboarding.TvTextField
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.delay

/** 02-05 Connect a Stremio account: email sign-in, then pick the account's addons and install them. */
@Composable
fun StremioLoginScreen(
    vm: StremioLoginViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onDone: () -> Unit,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is StremioLoginEvent.Installed -> {
                    Toast.makeText(context, resources.getQuantityString(R.plurals.stremio_installed, e.count, e.count), Toast.LENGTH_SHORT).show()
                    onDone()
                }
            }
        }
    }
    val help = stringResource(R.string.stremio_help_body)
    RemoteActions(options = listOf(RemoteOption(stringResource(R.string.stremio_help)) { Toast.makeText(context, help, Toast.LENGTH_LONG).show() }))

    MenuShell(
        active = RailDest.Settings,
        backdrop = PlaceholderArt.backdropFor("stremio"),
        dim = .8f,
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.hint_select)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Pill("Hold OK"), stringResource(R.string.stremio_help)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        contentStart = 80.dp,
        solidHints = false,
    ) {
        Column(Modifier.fillMaxSize().padding(top = 27.dp, end = 48.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(36.dp).background(ShashaColors.StremioTile, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    Text("S", color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(stringResource(R.string.stremio_kicker), color = ShashaColors.KickerSeries, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = 0.9.sp))
                    Text(
                        stringResource(if (s.email != null) R.string.stremio_title_connected else R.string.stremio_title),
                        color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 22.sp),
                    )
                }
            }
            when {
                s.checking -> Unit
                s.email == null -> SignIn(vm, s)
                else -> Connected(vm, s)
            }
        }
    }
}

@Composable
private fun SignIn(vm: StremioLoginViewModel, s: StremioLoginUi) {
    val first = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(
            Modifier.width(470.dp).background(ShashaColors.StremioCard, RoundedCornerShape(12.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text(stringResource(R.string.stremio_sign_in_kicker), color = ShashaColors.KickerSeries, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.84.sp))
            val labelStyle = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp, color = ShashaColors.TextSecondary)
            TvTextField(
                s.formEmail, { v -> vm.edit { it.copy(formEmail = v) } }, stringResource(R.string.stremio_email),
                Modifier.focusRequester(first), placeholder = "you@example.com", keyboardType = KeyboardType.Email, imeAction = ImeAction.Next,
                labelStyle = labelStyle, gap = 4.dp, fieldPadding = 8.dp,
            )
            TvTextField(
                s.password, { v -> vm.edit { it.copy(password = v) } }, stringResource(R.string.stremio_password),
                password = true, labelStyle = labelStyle, gap = 4.dp, fieldPadding = 8.dp,
            )
            Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                ShashaButton(
                    stringResource(if (s.busy) R.string.stremio_signing_in else R.string.stremio_sign_in), vm::signIn,
                    kind = ButtonKind.Primary, enabled = !s.busy, padding = PaddingValues(horizontal = 14.dp, vertical = 7.5.dp), fontSize = 9f, radius = 6.dp,
                )
            }
            s.error?.let { Text(it, color = ShashaColors.Warning, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp, lineHeight = 11.sp)) }
            Text(stringResource(R.string.stremio_privacy), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp, lineHeight = 10.5.sp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Perk(R.string.stremio_perk_addons, R.string.stremio_perk_addons_d, Modifier.weight(1f))
            Perk(R.string.stremio_perk_order, R.string.stremio_perk_order_d, Modifier.weight(1f))
            Perk(R.string.stremio_perk_token, R.string.stremio_perk_token_d, Modifier.weight(1f))
            Perk(R.string.stremio_perk_later, R.string.stremio_perk_later_d, Modifier.weight(1f))
        }
    }
    LaunchedEffect(Unit) { delay(48); runCatching { first.requestFocus() } }
}

@Composable
private fun Perk(title: Int, body: Int, modifier: Modifier) {
    Column(modifier.background(ShashaColors.PerkCard, RoundedCornerShape(9.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(stringResource(title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
        Text(stringResource(body), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp, lineHeight = 11.5.sp))
    }
}

@Composable
private fun Connected(vm: StremioLoginViewModel, s: StremioLoginUi) {
    val install = remember { FocusRequester() }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth().background(ShashaColors.ConnectedCard, RoundedCornerShape(9.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(20.dp).background(ShashaColors.Watched, CircleShape), contentAlignment = Alignment.Center) {
                    Text("✓", color = ShashaColors.ButtonPrimaryFg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
                    Text(
                        if (s.email.isNullOrBlank()) stringResource(R.string.stremio_signed_in) else stringResource(R.string.stremio_signed_in_as, s.email),
                        color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp),
                    )
                    Text(stringResource(R.string.stremio_found_body), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
                }
            }
            when {
                s.addonsLoading -> Text(stringResource(R.string.stremio_addons_loading), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp), modifier = Modifier.padding(8.dp))
                s.addons.isEmpty() -> Text(s.error ?: stringResource(R.string.stremio_addons_none), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp), modifier = Modifier.padding(8.dp))
                else -> LazyColumn(Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                    itemsIndexed(s.addons, key = { _, a -> a.addon.manifestUrl }) { i, a -> AddonRow(a) { vm.toggle(i) } }
                }
            }
        }
        Column(
            Modifier.width(230.dp).background(ShashaColors.PerkCard, RoundedCornerShape(12.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.stremio_on_this_tv), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = 0.75.sp))
            SummaryLine(stringResource(R.string.stremio_already), s.addons.count { it.installed }.toString())
            SummaryLine(stringResource(R.string.stremio_order), stringResource(R.string.stremio_order_kept))
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(ShashaColors.TrackDivider))
            val n = s.pickedCount
            ShashaButton(
                if (s.installing) stringResource(R.string.stremio_installing) else pluralStringResource(R.plurals.stremio_install_n, n, n),
                vm::install, Modifier.fillMaxWidth().focusRequester(install), kind = ButtonKind.Primary, enabled = n > 0 && !s.installing,
                padding = PaddingValues(vertical = 9.dp), fontSize = 10f, radius = 7.dp,
            )
            ShashaButton(stringResource(R.string.stremio_different_account), vm::signOut, Modifier.fillMaxWidth(), padding = PaddingValues(vertical = 7.5.dp), fontSize = 9f, radius = 6.dp)
        }
    }
    LaunchedEffect(s.addonsLoading) { if (!s.addonsLoading) { delay(48); runCatching { install.requestFocus() } } }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.5.sp), modifier = Modifier.weight(1f))
        Text(value, color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.5.sp))
    }
}

@Composable
private fun AddonRow(a: AccountAddon, onToggle: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val on = a.picked || a.installed
    val name = a.addon.name ?: a.host
    val note = stringResource(if (a.installed) R.string.stremio_note_installed else R.string.stremio_note_ready)
    Row(
        Modifier.fillMaxWidth().alpha(if (a.installed) 0.7f else 1f).focusRing(interaction, 7.dp)
            .background(ShashaColors.TabsBg, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Checkbox, enabled = !a.installed, onClick = onToggle)
            .semantics(mergeDescendants = true) { contentDescription = "$name, $note"; stateDescription = if (on) "✓" else "" }
            .padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            Modifier.size(16.dp).background(if (on) ShashaColors.Accent else Color.Transparent, RoundedCornerShape(4.dp))
                .border(1.dp, if (on) ShashaColors.Accent else ShashaColors.RadioOff, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) { if (on) Text("✓", color = ShashaColors.ButtonPrimaryFg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp)) }
        Box(Modifier.size(22.dp).background(ShashaColors.StremioTile, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase(), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(name, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
            if (a.host.isNotEmpty()) Text(a.host, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        }
        Text(note, color = if (a.installed) ShashaColors.TextMuted else ShashaColors.Watched, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp))
    }
}
