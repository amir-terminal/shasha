package app.shasha.tv.ui.screens.edithome

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.shasha.core.service.HomeChapter
import app.shasha.core.service.HomeRowId
import app.shasha.core.service.HomeRowPref
import app.shasha.core.service.RowShow
import app.shasha.core.sports.SportKind
import app.shasha.tv.R
import app.shasha.tv.ui.components.Backdrop
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.onboarding.ToggleRow
import app.shasha.tv.ui.screens.vod.sportName
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaColors

/**
 * 10.5 Edit Home (EditHome.dc.html, design px ÷ 2): the fixed hero card, then every Home row with when it shows,
 * and the hero's switches with the pinned team on the right. OK on a row changes its mode; Hold OK starts moving
 * it, ▲ ▼ move it, OK or Back puts it down.
 */
@Composable
fun EditHomeScreen(vm: EditHomeViewModel, onDone: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var moving by remember { mutableStateOf<Int?>(null) }
    BackHandler { if (moving != null) moving = null else onDone() }
    val first = remember { FocusRequester() }
    val resetFocus = remember { FocusRequester() }
    val movingFocus = remember { FocusRequester() }
    LaunchedEffect(s.loaded) { if (s.loaded) runCatching { first.requestFocus() } }

    Box(Modifier.fillMaxSize()) {
        Backdrop(PlaceholderArt.backdropFor("home"), dim = 0.55f)
        Box(Modifier.fillMaxSize().background(ShashaColors.EditHomeScrim))
        // Header: kicker, title and what this page does; Reset and Done on the end side.
        Row(Modifier.fillMaxWidth().padding(start = 80.dp, end = 80.dp, top = 32.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(stringResource(R.string.eh_kicker), color = ShashaColors.Accent, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = 0.16.em))
                Text(stringResource(R.string.eh_title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 32.sp, letterSpacing = (-0.02).em, lineHeight = 32.sp))
                Text(stringResource(R.string.eh_intro), color = ShashaColors.EditHomeIntro, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.5.sp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ShashaButton(stringResource(R.string.eh_reset), { vm.reset() }, Modifier.focusRequester(resetFocus), padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), fontSize = 9f, radius = 7.dp)
                ShashaButton(stringResource(R.string.eh_done), onDone, kind = ButtonKind.Primary, padding = PaddingValues(horizontal = 15.dp, vertical = 8.dp), fontSize = 9.5f, radius = 7.dp)
            }
        }
        // Rows (left, 1000 px).
        Column(Modifier.padding(start = 80.dp, top = 130.dp, bottom = 52.dp).width(500.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            HeroCard()
            LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp), contentPadding = PaddingValues(vertical = 3.dp, horizontal = 2.dp)) {
                itemsIndexed(s.rows, key = { _, r -> r.id.key }) { i, r ->
                    val isMoving = moving == i
                    LaunchedEffect(isMoving) { if (isMoving) runCatching { movingFocus.requestFocus() } }
                    RowItem(
                        r, s, isMoving,
                        onOk = { if (moving != null) moving = null else vm.cycle(i) },
                        onMove = { moving = i },
                        modifier = Modifier
                            // Up from the first row goes to Reset and Done, not across to the hero's switches.
                            .then(if (i == 0) Modifier.focusRequester(first).focusProperties { up = resetFocus } else Modifier)
                            .then(if (isMoving) Modifier.focusRequester(movingFocus) else Modifier)
                            .onPreviewKeyEvent { e ->
                                if (moving != i || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                val d = when (e.key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; else -> return@onPreviewKeyEvent e.key == Key.DirectionLeft || e.key == Key.DirectionRight }
                                val to = (i + d).coerceIn(0, s.rows.lastIndex)
                                if (to != i) { vm.move(i, d); moving = to }
                                true
                            },
                    )
                }
            }
        }
        // The hero's switches and the pinned team (right, 560 px).
        Column(Modifier.align(Alignment.TopEnd).padding(end = 80.dp, top = 130.dp).width(280.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(stringResource(R.string.eh_the_hero), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.14.em))
            val l = s.layout
            Switch(R.string.eh_auto, R.string.eh_auto_line, l.autoBigNights) { vm.toggle { it.copy(autoBigNights = !it.autoBigNights) } }
            Switch(R.string.eh_intro_sweep, R.string.eh_intro_sweep_line, l.eventIntro) { vm.toggle { it.copy(eventIntro = !it.eventIntro) } }
            Switch(R.string.eh_tint, R.string.eh_tint_line, l.teamColours) { vm.toggle { it.copy(teamColours = !it.teamColours) } }
            Switch(R.string.eh_spoil, R.string.eh_spoil_line, l.hideScores) { vm.toggle { it.copy(hideScores = !it.hideScores) } }
            PinnedTeam(s.teams.firstOrNull { it.pinned }?.name, enabled = s.teams.isNotEmpty(), onClick = vm::nextPinned)
        }
        Text(
            stringResource(if (moving != null) R.string.eh_moving else R.string.eh_footer), color = ShashaColors.TextSecondary,
            style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp), modifier = Modifier.align(Alignment.BottomStart).padding(start = 80.dp, bottom = 26.dp),
        )
    }
}

/** "Hero · Tonight for you": always on top, not movable. */
@Composable
private fun HeroCard() {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 2.dp).background(Brush.linearGradient(listOf(ShashaColors.EditHomeHeroStart, ShashaColors.EditHomeHeroEnd)), shape)
            .border(0.5.dp, ShashaColors.White14, shape).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(R.drawable.ic_lock), contentDescription = null, tint = ShashaColors.EditHomeGold, modifier = Modifier.size(11.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(stringResource(R.string.eh_hero_row), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.5.sp))
            Text(stringResource(R.string.eh_hero_row_line), color = ShashaColors.EditHomeHeroLine, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
        Text(stringResource(R.string.eh_fixed), color = ShashaColors.EditHomeGold, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.1.em))
    }
}

@Composable
private fun RowItem(r: HomeRowPref, s: EditHomeState, moving: Boolean, onOk: () -> Unit, onMove: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    val hidden = r.show == RowShow.HIDDEN
    // The focused row steps 6 dp toward the content, as on the board; eased, not a jump.
    val shift by animateDpAsState(if (focused) 6.dp else 0.dp, tween(if (LocalReduceMotion.current) 0 else 160), label = "row-shift")
    val (title, line) = rowText(r.id, s)
    val mode = modeLabel(r.show)
    val moveLabel = stringResource(R.string.eh_move)
    Row(
        modifier.zIndex(if (focused) 1f else 0f).offset(x = shift).fillMaxWidth()
            // Hold OK starts moving the row (its only option, so no menu).
            .remoteOptions(listOf(RemoteOption(moveLabel, direct = true, onSelect = onMove)))
            .focusRing(interaction, 8.dp)
            .background(if (focused) ShashaColors.EditHomeRowOn else ShashaColors.EditHomeRow, shape)
            .then(if (focused) Modifier else Modifier.border(0.5.dp, ShashaColors.EditHomeRowBorder, shape))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onOk)
            .semantics(mergeDescendants = true) { contentDescription = "$title, $line"; stateDescription = mode }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val arrows = if (moving) ShashaColors.Accent else ShashaColors.EditHomeChevron
        Column(Modifier.width(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("▲", color = arrows, style = TextStyle(fontSize = 6.sp))
            Text("▼", color = arrows, style = TextStyle(fontSize = 6.sp))
        }
        Box(Modifier.size(4.dp, 20.dp).background(rowColour(r.id), RoundedCornerShape(2.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = ShashaColors.TextPrimary.copy(alpha = if (hidden) 0.45f else 1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.5.sp))
            Text(line, color = ShashaColors.GameCardMeta, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
        if ((r.id as? HomeRowId.Sport)?.sport == s.main && s.main != null) {
            Text(stringResource(R.string.eh_main_sport), color = ShashaColors.Accent, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.sp, letterSpacing = 0.1.em),
                modifier = Modifier.background(ShashaColors.KeyFocused, CircleShape).padding(horizontal = 5.dp, vertical = 2.dp))
        }
        val (bg, fg) = when (r.show) {
            RowShow.ALWAYS -> ShashaColors.ListChipSelected to ShashaColors.Bg
            RowShow.HIDDEN -> ShashaColors.White6 to ShashaColors.EditHomeChevron
            else -> ShashaColors.White12 to ShashaColors.TextPrimary
        }
        Row(Modifier.background(bg, CircleShape).padding(horizontal = 7.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(mode, color = fg, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp))
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = fg, modifier = Modifier.size(7.dp))
        }
    }
}

@Composable
private fun modeLabel(m: RowShow): String = stringResource(
    when (m) { RowShow.ALWAYS -> R.string.eh_mode_always; RowShow.WHEN_ON -> R.string.eh_mode_when_on; RowShow.DURING_EVENT -> R.string.eh_mode_during; RowShow.HIDDEN -> R.string.eh_mode_hidden },
)

@Composable
private fun rowText(id: HomeRowId, s: EditHomeState): Pair<String, String> = when (id) {
    is HomeRowId.Sport -> {
        val f = s.follows[id.sport]
        val leagues = f?.leagues.orEmpty()
        val line = when {
            f == null || (leagues.isEmpty() && f.teams == 0) -> stringResource(R.string.eh_no_follows)
            leagues.isEmpty() -> pluralStringResource(R.plurals.eh_teams, f.teams, f.teams)
            f.teams == 0 -> stringResource(R.string.eh_follows_all_games, leagues.joinToString(", "))
            else -> pluralStringResource(R.plurals.eh_more_teams, f.teams, leagues.joinToString(", "), f.teams)
        }
        stringResource(sportName(id.sport)) to line
    }
    is HomeRowId.Chapter -> when (id.chapter) {
        HomeChapter.CONTINUE -> stringResource(R.string.eh_row_continue) to stringResource(R.string.eh_row_continue_line)
        HomeChapter.LIVE -> stringResource(R.string.eh_row_live) to stringResource(R.string.eh_row_live_line)
        HomeChapter.MOVIES -> stringResource(R.string.eh_row_movies) to stringResource(R.string.eh_row_movies_line)
        HomeChapter.SERIES -> stringResource(R.string.eh_row_series) to stringResource(R.string.eh_row_series_line)
        HomeChapter.POPULAR -> stringResource(R.string.eh_row_popular) to stringResource(R.string.eh_row_popular_line)
        HomeChapter.ADDONS -> stringResource(R.string.eh_row_addons) to stringResource(R.string.eh_row_addons_line)
        HomeChapter.KIDS -> stringResource(R.string.eh_row_kids) to stringResource(R.string.eh_row_kids_line)
        HomeChapter.SPORTS -> stringResource(R.string.sport_football) to ""
    }
}

private fun rowColour(id: HomeRowId): Color = when (id) {
    is HomeRowId.Sport -> when (id.sport) {
        SportKind.FOOTBALL -> ShashaColors.Accent
        SportKind.FIGHT, SportKind.BOXING -> ShashaColors.RowFight
        SportKind.ATHLETICS -> ShashaColors.RowGames
        else -> ShashaColors.RowOther
    }
    is HomeRowId.Chapter -> when (id.chapter) {
        HomeChapter.CONTINUE, HomeChapter.SERIES -> ShashaColors.RowContinue
        HomeChapter.LIVE -> ShashaColors.RowChannels
        else -> ShashaColors.RowFilms
    }
}

@Composable
private fun Switch(title: Int, line: Int, on: Boolean, onToggle: () -> Unit) {
    ToggleRow(
        stringResource(title), on, { onToggle() }, Modifier.fillMaxWidth(), subtitle = stringResource(line),
        background = ShashaColors.White6, padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp), titleSize = 9f,
    )
}

/** Pinned team: OK goes to the next followed team (after the last, none). */
@Composable
private fun PinnedTeam(name: String?, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    val shown = name ?: stringResource(R.string.eh_pinned_none)
    Row(
        Modifier.fillMaxWidth().focusRing(interaction, 8.dp).background(ShashaColors.White6, shape).border(0.5.dp, ShashaColors.White10, shape)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { stateDescription = shown }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(stringResource(R.string.eh_pinned), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
            Text(stringResource(R.string.eh_pinned_line), color = ShashaColors.GameCardMeta, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
        Row(Modifier.background(ShashaColors.White10, CircleShape).padding(horizontal = 7.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (name != null) Box(Modifier.size(7.dp).background(ShashaColors.TextPrimary, CircleShape).border(1.dp, ShashaColors.EditHomeGold, CircleShape))
            Text(shown, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp))
        }
    }
}
