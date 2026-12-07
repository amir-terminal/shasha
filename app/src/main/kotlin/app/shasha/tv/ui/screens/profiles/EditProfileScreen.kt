package app.shasha.tv.ui.screens.profiles

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.service.AgeLimit
import app.shasha.tv.R
import app.shasha.tv.data.db.StartScreen
import app.shasha.tv.platform.LocaleController
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ChoiceDialog
import app.shasha.tv.ui.components.DialogFrame
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.ProfileAvatar
import app.shasha.tv.ui.components.ProfileColors
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.profileColors
import app.shasha.tv.ui.components.profileInitial
import app.shasha.tv.ui.screens.onboarding.ObChip
import app.shasha.tv.ui.screens.onboarding.ToggleRow
import app.shasha.tv.ui.screens.onboarding.TvTextField
import app.shasha.tv.ui.screens.onboarding.ValueRow
import app.shasha.tv.ui.screens.onboarding.label
import app.shasha.tv.ui.screens.pin.PinScreen
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaFocus
import app.shasha.tv.ui.theme.ShashaType
import java.util.Locale

/**
 * 02-03 Edit profile (Add profile when new). Left: avatar, colours, name, PIN lock, language, kids.
 * Right: start screen tiles (+ group chips), Save / Cancel / Delete. Focus starts on the selected
 * start tile (drawn with the ring). Hold OK = Save. Back asks before dropping changes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditProfileScreen(
    vm: EditProfileViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onDone: () -> Unit,
) {
    val draft by vm.draft.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val isOwner by vm.isOwner.collectAsStateWithLifecycle()
    val canDelete by vm.canDelete.collectAsStateWithLifecycle()
    val followsTeams by vm.followsTeams.collectAsStateWithLifecycle()
    val followed by vm.followed.collectAsStateWithLifecycle()
    val teamsRow = remember { FocusRequester() }
    // Focus goes back to the row once the teams screen has left the tree (asking at once finds nothing).
    var backToTeams by remember { mutableStateOf(false) }
    LaunchedEffect(backToTeams) {
        if (backToTeams) { kotlinx.coroutines.delay(48); runCatching { teamsRow.requestFocus() }; backToTeams = false }
    }
    val confirmDelete by vm.confirmDelete.collectAsStateWithLifecycle()
    val pin by vm.pin.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val res = LocalResources.current
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var askingInterests by rememberSaveable { mutableStateOf(false) }
    val interestsRow = remember { FocusRequester() }
    val startFocus = remember { FocusRequester() }
    val pinRow = remember { FocusRequester() }
    val kidsRow = remember { FocusRequester() }
    val deleteButton = remember { FocusRequester() }

    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                EditEvent.Saved -> { Toast.makeText(context, R.string.pe_saved, Toast.LENGTH_SHORT).show(); onDone() }
                is EditEvent.Deleted -> { Toast.makeText(context, res.getString(R.string.who_deleted, e.name), Toast.LENGTH_SHORT).show(); onDone() }
                is EditEvent.Message -> Toast.makeText(context, e.text, Toast.LENGTH_SHORT).show()
                EditEvent.AskInterests -> picking = "interests-new"
            }
        }
    }

    val d = draft ?: return
    val tile = StartTiles.firstOrNull { it.screen == d.start } ?: StartTiles.first()
    val (tone, ink) = profileColors(d.colorIndex)
    val back = { if (vm.dirty) leaving = true else onDone() }

    MenuShell(
        active = RailDest.Settings,
        backdrop = tile.art,
        dim = .85f,
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.hint_choose)),
            Hint(HintKey.Back, stringResource(R.string.hint_cancel)),
            Hint(HintKey.Pill(stringResource(R.string.key_hold_ok)), stringResource(R.string.hint_save)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
    ) {
        Row(Modifier.fillMaxSize().padding(top = 48.dp, end = 48.dp)) {
            // Left column (176 → 596 px).
            Column(
                Modifier.width(210.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                Text(
                    stringResource(if (vm.isNew) R.string.pe_kicker_add else R.string.pe_kicker), color = ShashaColors.TextMuted,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = 0.14.em),
                )
                Box(
                    Modifier.size(110.dp).drawWithContent {
                        drawContent()
                        val w = 2.5.dp.toPx()
                        drawCircle(ShashaFocus.RingColor, radius = size.minDimension / 2 + 4.dp.toPx() + w / 2, center = Offset(size.width / 2, size.height / 2), style = Stroke(w))
                    },
                ) {
                    ProfileAvatar(profileInitial(d.name), tone, ink, 110.dp, shade = ShashaColors.White14)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProfileColors.indices.forEach { i -> ColourDot(i, i == d.colorIndex) { vm.setColor(i) } }
                }
                TvTextField(
                    d.name, vm::setName, stringResource(R.string.pe_name), keyboardType = KeyboardType.Text,
                    labelStyle = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp, color = ShashaColors.TextMuted), gap = 4.dp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    ToggleRow(
                        stringResource(R.string.pe_pin), d.pinEnabled, { vm.togglePin() }, Modifier.focusRequester(pinRow),
                        subtitle = stringResource(R.string.pe_pin_sub), background = ShashaColors.White6,
                    )
                    if (!d.kids) {
                        ValueRow(
                            stringResource(R.string.pe_interests), stringResource(R.string.pe_interests_sub),
                            d.interests.map { stringResource(interestName(it)) }.joinToString(", ").ifEmpty { stringResource(R.string.pe_interests_none) },
                            { picking = "interests" }, Modifier.focusRequester(interestsRow),
                        )
                        if (!vm.isNew) {
                            ValueRow(
                                stringResource(R.string.pe_teams), stringResource(R.string.pe_teams_sub),
                                when (followed.size) {
                                    0 -> stringResource(R.string.pe_teams_none)
                                    1 -> followed.first()
                                    else -> stringResource(R.string.pe_teams_more, followed.first(), followed.size - 1)
                                },
                                { vm.openTeams(); picking = "teams" }, Modifier.focusRequester(teamsRow),
                            )
                        }
                    }
                    ValueRow(
                        stringResource(R.string.pe_language), stringResource(R.string.pe_language_sub),
                        d.language?.let(::nativeName) ?: stringResource(R.string.pe_language_app),
                        { picking = "language" },
                    )
                    if (!isOwner) {
                        ToggleRow(
                            stringResource(R.string.pe_kids), d.kids, { vm.toggleKids() }, Modifier.focusRequester(kidsRow),
                            subtitle = stringResource(R.string.pe_kids_sub, stringResource(d.ageLimit.label())), background = ShashaColors.White6,
                        )
                        if (d.kids) {
                            ValueRow(stringResource(R.string.pe_kids_limit), "", stringResource(d.ageLimit.label()), { picking = "age" })
                        }
                    }
                }
            }
            Spacer(Modifier.width(42.dp))
            // Right: where to start.
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.pe_start_title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 22.sp))
                    Text(stringResource(R.string.pe_start_body), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.5.sp))
                }
                StartTiles.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        row.forEach { t ->
                            StartTileCard(
                                t, selected = t.screen == d.start, onClick = { vm.setStart(t.screen) },
                                modifier = Modifier.weight(1f).then(if (t.screen == d.start) Modifier.focusRequester(startFocus) else Modifier),
                            )
                        }
                    }
                }
                if (d.start == StartScreen.CHANNEL_GROUP) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(5.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.pe_group_label), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
                        val shown = (listOfNotNull(d.group) + groups).distinct().take(12)
                        shown.forEach { g -> ObChip(g, g == d.group, { vm.setGroup(g) }) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    ShashaButton(stringResource(R.string.pe_save), vm::save, kind = ButtonKind.Primary, padding = PaddingValues(horizontal = 18.dp, vertical = 8.5.dp), radius = 7.dp)
                    ShashaButton(stringResource(R.string.pe_cancel), back, padding = PaddingValues(horizontal = 15.dp, vertical = 8.5.dp), radius = 7.dp)
                    Spacer(Modifier.weight(1f))
                    if (!vm.isNew && canDelete) {
                        ShashaButton(
                            stringResource(R.string.pe_delete), vm::askDelete, Modifier.focusRequester(deleteButton), kind = ButtonKind.Danger,
                            padding = PaddingValues(horizontal = 13.dp, vertical = 8.5.dp), fontSize = 9f, radius = 7.dp,
                        )
                    }
                }
            }
        }
    }

    RemoteActions(options = listOf(RemoteOption(stringResource(R.string.pe_save), direct = true) { vm.save() }))
    LaunchedEffect(Unit) { runCatching { startFocus.requestFocus() } }

    when (picking) {
        "interests", "interests-new" -> {
            val isNewStep = picking == "interests-new"
            val close = { picking = null; runCatching { interestsRow.requestFocus() }; Unit }
            InterestsScreen(
                profileName = d.name, picks = d.interests, suggest = d.homeSuggest, step = null, followsTeams = followsTeams,
                onToggle = vm::toggleInterest, onToggleSuggest = vm::toggleSuggest,
                onContinue = { picking = null; if (isNewStep) vm.interestsDone(save = true) else close() },
                onSkip = if (isNewStep) ({ picking = null; vm.interestsDone(save = true, skip = true) }) else null,
                onBack = close,
            )
        }
        "teams" -> app.shasha.tv.ui.screens.teams.TeamsScreen(d.name, vm.follows) {
            vm.closeTeams(); picking = null; backToTeams = true
        }
        "language" -> {
            val tags = listOf<String?>(null) + LocaleController.offered
            val labels = tags.map { it?.let(::nativeName) ?: stringResource(R.string.pe_language_app) }
            ChoiceDialog(stringResource(R.string.pe_language), labels, tags.indexOf(d.language).coerceAtLeast(0), { vm.setLanguage(tags[it]); picking = null }, { picking = null })
        }
        "age" -> {
            val limits = AgeLimit.entries
            ChoiceDialog(stringResource(R.string.pe_kids_limit), limits.map { stringResource(it.label()) }, limits.indexOf(d.ageLimit), { vm.setAge(limits[it]); picking = null }, { picking = null })
        }
    }

    if (confirmDelete) {
        DeleteDialog(d.name, onDelete = vm::delete, onCancel = { vm.cancelDelete(); runCatching { deleteButton.requestFocus() } })
    }

    if (leaving) {
        LeaveDialog(onLeave = { leaving = false; onDone() }, onStay = { leaving = false; runCatching { startFocus.requestFocus() } })
    }

    // When the pad closes (done or Back), focus goes back to the row that opened it, not to the rail.
    val padOpener = remember { java.util.concurrent.atomic.AtomicReference<FocusRequester?>(null) }
    LaunchedEffect(pin == null) {
        if (pin == null) padOpener.getAndSet(null)?.let { runCatching { it.requestFocus() } }
    }
    pin?.let { ui ->
        val returnTo = if (ui.mode is app.shasha.tv.ui.screens.pin.PinMode.Owner) kidsRow else pinRow
        padOpener.set(returnTo)
        PinScreen(
            ui,
            onDigit = vm.pin::digit, onDelete = vm.pin::delete, onClear = vm.pin::clear,
            onBack = { vm.pin.cancel() },
            onContinue = vm.pin::proceed, onLockAgain = vm.pin::lockAgain,
        )
    }

    BackHandler(enabled = pin == null && !confirmDelete && !leaving && picking == null, onBack = back)
}

/** The language's own name ("العربية", "Français"), as on the 02-03 value chip. */
private fun nativeName(tag: String): String {
    val l = Locale.forLanguageTag(tag)
    return l.getDisplayLanguage(l).replaceFirstChar { it.titlecase(l) }
}

@Composable
private fun ColourDot(index: Int, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val label = stringResource(R.string.pe_colour, index + 1)
    Box(
        Modifier
            .size(22.dp)
            .focusRing(interaction, 11.dp)
            .then(if (selected) Modifier.border(1.5.dp, ShashaColors.TextPrimary, CircleShape).padding(3.dp) else Modifier)
            .background(ProfileColors[index].first, CircleShape)
            .clickable(interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label; this.selected = selected },
    )
}

@Composable
private fun StartTileCard(t: StartTile, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val label = stringResource(t.screen.label())
    val desc = stringResource(t.desc)
    Column(
        modifier
            .drawWithContent {
                drawContent()
                // 02-03: the chosen tile keeps a 4 px accent outline (6 px out); focus adds the usual ring.
                if (selected && !focused) {
                    val w = 2.dp.toPx(); val out = 3.dp.toPx() + w / 2
                    drawRoundRect(
                        ShashaFocus.RingColor, topLeft = Offset(-out, -out),
                        size = androidx.compose.ui.geometry.Size(size.width + 2 * out, size.height + 2 * out),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(9.dp.toPx() + out), style = Stroke(w),
                    )
                }
            }
            .focusRing(interaction, 9.dp)
            .clickable(interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$label. $desc"; this.selected = selected },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(94.dp).clip(RoundedCornerShape(9.dp))) {
            Image(painterResource(t.art), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to ShashaColors.TileScrim)))
            Row(Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Image(painterResource(t.icon), null, Modifier.size(13.dp), colorFilter = ColorFilter.tint(ShashaColors.TextPrimary))
                Text(label, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp))
            }
            if (selected) {
                Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(18.dp).background(ShashaColors.Accent, CircleShape), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_check), null, Modifier.size(10.dp), colorFilter = ColorFilter.tint(ShashaColors.Bg))
                }
            }
        }
        Text(desc, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp), modifier = Modifier.padding(horizontal = 2.dp))
    }
}

@Composable
private fun LeaveDialog(onLeave: () -> Unit, onStay: () -> Unit) {
    val stay = remember { FocusRequester() }
    DialogFrame(onStay, width = 260.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.pe_discard_title), color = ShashaColors.TextPrimary, style = ShashaType.ScreenTitle)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShashaButton(stringResource(R.string.pe_keep_editing), onStay, Modifier.focusRequester(stay), kind = ButtonKind.Primary)
                ShashaButton(stringResource(R.string.pe_discard), onLeave)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { stay.requestFocus() } }
}
