package app.shasha.tv.ui.screens.matchday

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.MatchDayRules
import app.shasha.core.sports.SwitchTrigger
import app.shasha.tv.R
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.playback.MatchDayLog
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.live.rememberTimeFormat
import app.shasha.tv.ui.screens.vod.GameItem
import app.shasha.tv.ui.screens.vod.tone
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

/*
 * 6.14 Match day (MatchDay.dc.html = 04-05, design px ÷ 2): the auto-switch toggle (first focus), followed games
 * in priority order, "Switch when" chips and the two fixed rules on the left; Now watching and What happened on
 * the right. The board's "Big chance" chip is left out (no provider reports it).
 */

private const val SHOWN = MatchDayRules.SHOWN

@Composable
fun MatchDayScreen(
    vm: MatchDayViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onChannel: (String) -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val games by vm.engine.games.collectAsStateWithLifecycle()
    val log by vm.engine.log.collectAsStateWithLifecycle()
    val loading by vm.engine.loading.collectAsStateWithLifecycle()
    val playback by vm.player.state.collectAsStateWithLifecycle()
    val clock by vm.clock.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(clock)
    val toggle = remember { FocusRequester() }
    // The followed game on screen (the player keeps playing it underneath this screen only in PiP, M11).
    val watchingId = remember(playback, games) { vm.engine.watchingId() }
    val watching = games.firstOrNull { it.game.id == watchingId }

    // A game no channel shows: say so under the list for a few seconds.
    var noChannel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(noChannel) { if (noChannel != null) { kotlinx.coroutines.delay(4_000); noChannel = null } }
    fun watch(item: GameItem) {
        val c = vm.watch(item)
        if (c == null) noChannel = item.game.id else onChannel(c.key)
    }

    val toggleLabel = stringResource(R.string.md_toggle)
    RemoteActions(options = listOf(RemoteOption(toggleLabel, colorKey = ColorKey.Yellow) { vm.toggleAuto() }))

    MenuShell(
        active = RailDest.Sports,
        backdrop = PlaceholderArt.backdropFor("sports"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.md_hint_watch)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), stringResource(R.string.md_not_today)),
            Hint(HintKey.Pill(stringResource(R.string.key_hold_ok)), stringResource(R.string.md_reorder)),
            Hint(HintKey.Colour(ColorKey.Yellow), toggleLabel),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        contentStart = 76.dp,
        background = { Scene() },
    ) {
        Row(Modifier.fillMaxSize().padding(top = 24.dp, end = 32.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.md_kicker), color = ShashaColors.MatchDayGreen, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.14.em))
                        Text(stringResource(R.string.md_title), color = ShashaColors.TextPrimary, modifier = Modifier.semantics { heading() },
                            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 22.sp))
                        Text(stringResource(R.string.md_sub), color = ShashaColors.TextSecondary, style = body(9.sp))
                    }
                    AutoSwitch(settings.autoSwitch, watching != null, games.size - (if (watching != null) 1 else 0), Modifier.focusRequester(toggle), vm::toggleAuto)
                }
                Label(stringResource(R.string.md_games_label))
                Games(games, loading, watchingId, time, ::watch, vm.engine::moveUp, vm.engine::moveDown, vm.engine::setAside)
                if (noChannel != null) Text(stringResource(R.string.md_no_channel), color = ShashaColors.MatchDayRed, style = body(7.5.sp))
                Label(stringResource(R.string.md_switch_when), Modifier.padding(top = 2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(
                        SwitchTrigger.GOAL to R.string.md_trigger_goal, SwitchTrigger.RED_CARD to R.string.md_trigger_red,
                        SwitchTrigger.PENALTY to R.string.md_trigger_penalty, SwitchTrigger.KICK_OFF to R.string.md_trigger_kickoff,
                        SwitchTrigger.CLOSE_FINISH to R.string.md_trigger_close,
                    ).forEach { (t, label) -> TriggerChip(stringResource(label), t in settings.triggers) { vm.toggle(t) } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RulePill(R.string.md_go_back, R.string.md_go_back_value)
                    RulePill(R.string.md_never, R.string.md_never_value)
                }
            }
            Aside(watching, log, ::watch)
        }
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(48)
        runCatching { toggle.requestFocus() }
    }
}

@Composable
private fun Scene() {
    val context = LocalContext.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    Box(Modifier.fillMaxSize().background(ShashaColors.Bg)) {
        AsyncImage(
            model = remember { ImageRequest.Builder(context).data(R.drawable.backdrop_stadium).size(960, 540).build() },
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
        )
        val stops = arrayOf(0f to ShashaColors.MatchDayScrim0, .6f to ShashaColors.MatchDayScrim1, 1f to ShashaColors.MatchDayScrim2)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(*(if (ltr) stops else stops.map { (1f - it.first) to it.second }.reversed().toTypedArray()))))
    }
}

/** The big toggle (16/22 px padding, 64×36 track on the board). */
@Composable
private fun AutoSwitch(on: Boolean, watching: Boolean, following: Int, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    val title = stringResource(if (on) R.string.md_auto_on else R.string.md_auto_off)
    val sub = if (on) stringResource(R.string.md_auto_sub_on, if (watching) 1 else 0, following.coerceAtLeast(0)) else stringResource(R.string.md_auto_sub_off)
    Row(
        modifier.focusRing(interaction, 8.dp, scale = 1.04f).clip(shape).background(if (on) ShashaColors.MatchDayGreenSoft else ShashaColors.White7)
            .clickable(interaction, indication = null, role = Role.Switch, onClick = onClick)
            .semantics(mergeDescendants = true) { stateDescription = title }
            .padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(32.dp, 18.dp).background(if (on) ShashaColors.MatchDayGreen else ShashaColors.MatchDayTrackOff, RoundedCornerShape(9.dp))) {
            Box(Modifier.offset(x = if (on) 16.dp else 2.dp, y = 2.dp).size(14.dp).background(ShashaColors.TextPrimary, CircleShape))
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = ShashaColors.TextPrimary, style = body(9.5.sp, FontWeight.Bold))
            Text(sub, color = ShashaColors.TextSecondary, style = body(7.sp))
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) =
    Text(text, color = ShashaColors.SportsChannel, modifier = modifier.semantics { heading() }, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.12.em))

@Composable
private fun Games(
    games: List<GameItem>, loading: Boolean, watchingId: String?, time: (Long) -> String,
    onWatch: (GameItem) -> Unit, onUp: (String) -> Unit, onDown: (String) -> Unit, onAside: (String) -> Unit,
) {
    if (games.isEmpty()) {
        Text(stringResource(if (loading) R.string.md_games_loading else R.string.md_games_empty), color = ShashaColors.TextSecondary, style = body(8.5.sp),
            modifier = Modifier.padding(vertical = 6.dp))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        games.take(SHOWN).forEachIndexed { i, item -> GameRow(i + 1, item, item.game.id == watchingId, time, i > 0, i < games.size - 1, onWatch, onUp, onDown, onAside) }
        if (games.size > SHOWN) {
            val more = games.size - SHOWN
            Text(pluralStringResource(R.plurals.md_more_games, more, more), color = ShashaColors.SportsNote, style = body(7.sp))
        }
    }
}

/** One followed game: its place, colour, score, league and channel, clock and tags. */
@Composable
private fun GameRow(
    n: Int, item: GameItem, watching: Boolean, time: (Long) -> String, canUp: Boolean, canDown: Boolean,
    onWatch: (GameItem) -> Unit, onUp: (String) -> Unit, onDown: (String) -> Unit, onAside: (String) -> Unit,
) {
    val g = item.game
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    val live = g.status == GameStatus.LIVE
    val score = if (g.homeScore != null && g.awayScore != null) "${g.homeScore} – ${g.awayScore}" else "–"
    val round = g.round?.let { r -> FollowCatalog.matchday(r)?.let { stringResource(R.string.mn_matchday, it) } ?: r }
    val league = g.competitionId?.let { FollowCatalog.byId(it)?.name } ?: g.competition.substringAfterLast(" · ")
    val sub = listOfNotNull(league, round, item.best?.channel?.name ?: stringResource(R.string.sr_no_channel)).joinToString(" · ")
    val clock = when (g.status) {
        GameStatus.LIVE -> g.clock ?: g.minute?.let { "$it′" }.orEmpty()
        GameStatus.SCHEDULED -> time(g.kickoffMs)
        GameStatus.FINISHED -> stringResource(R.string.home_game_ft)
    }
    val tag = when {
        watching -> stringResource(R.string.md_tag_watching)
        g.status == GameStatus.SCHEDULED -> stringResource(R.string.md_tag_starts, time(g.kickoffMs))
        MatchDayRules.scoreOnly(g) -> stringResource(R.string.md_tag_score_only)
        else -> stringResource(R.string.md_tag_alerts)
    }
    val up = stringResource(R.string.md_move_up)
    val down = stringResource(R.string.md_move_down)
    val aside = stringResource(R.string.md_not_today)
    Row(
        Modifier.fillMaxWidth()
            .remoteOptions(listOfNotNull(
                RemoteOption(up) { onUp(g.id) }.takeIf { canUp },
                RemoteOption(down) { onDown(g.id) }.takeIf { canDown },
                RemoteOption(aside, colorKey = ColorKey.Blue) { onAside(g.id) },
            ))
            .focusRing(interaction, 8.dp, scale = 1.02f).clip(shape).background(ShashaColors.MatchDayRow)
            .clickable(interaction, indication = null, role = Role.Button) { onWatch(item) }
            .semantics(mergeDescendants = true) { contentDescription = listOf("$n", g.home.name, score, g.away.name, sub, clock, tag).joinToString(", ") }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(Modifier.size(17.dp).background(ShashaColors.White10, CircleShape), contentAlignment = Alignment.Center) {
            Text("$n", color = ShashaColors.TextPrimary, style = body(8.sp, FontWeight.Bold))
        }
        Box(Modifier.size(6.dp, 20.dp).background(g.home.tone(), RoundedCornerShape(2.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(
                buildAnnotatedString {
                    append(g.home.name + "  ")
                    withStyle(SpanStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold)) { append(score) }
                    append("  " + g.away.name)
                },
                color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(9.5.sp, FontWeight.SemiBold),
            )
            Text(sub, color = ShashaColors.SportsChannel, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.sp))
        }
        Text(clock, color = if (live) ShashaColors.FollowKicker else ShashaColors.SportsChannel, textAlign = TextAlign.End, maxLines = 1,
            modifier = Modifier.width(45.dp), style = body(7.5.sp, FontWeight.Bold))
        Text(tag, color = ShashaColors.TextSecondary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.sp),
            modifier = Modifier.background(ShashaColors.White10, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 2.dp))
    }
}

/** A "Switch when" chip: white with a tick when on. */
@Composable
private fun TriggerChip(text: String, on: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val fg = if (on) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary
    Row(
        Modifier.focusRing(interaction, 12.dp, scale = 1.05f).clip(RoundedCornerShape(12.dp))
            .background(if (on) ShashaColors.ButtonPrimaryBg else ShashaColors.White10)
            .clickable(interaction, indication = null, role = Role.Checkbox, onClick = onClick)
            .semantics(mergeDescendants = true) { selected = on }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(9.dp).border(1.dp, fg, RoundedCornerShape(2.5.dp)), contentAlignment = Alignment.Center) {
            if (on) Text("✓", color = fg, style = body(6.sp, FontWeight.Bold))
        }
        Text(text, color = fg, maxLines = 1, style = body(8.sp, FontWeight.SemiBold))
    }
}

@Composable
private fun RulePill(format: Int, value: Int) {
    val v = stringResource(value)
    val text = stringResource(format, v)
    val i = text.indexOf(v)
    Text(
        buildAnnotatedString {
            if (i < 0) append(text) else {
                append(text.substring(0, i))
                withStyle(SpanStyle(color = ShashaColors.TextPrimary, fontWeight = FontWeight.Bold)) { append(v) }
                append(text.substring(i + v.length))
            }
        },
        color = ShashaColors.TextSecondary, style = body(8.sp),
        modifier = Modifier.background(ShashaColors.MatchDayRow, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun Aside(watching: GameItem?, log: List<MatchDayLog>, onWatch: (GameItem) -> Unit) {
    Column(
        Modifier.width(260.dp).fillMaxSize().clip(RoundedCornerShape(11.dp)).background(ShashaColors.MatchDayPanel)
            .border(0.5.dp, ShashaColors.MatchDayLine, RoundedCornerShape(11.dp)).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Label(stringResource(R.string.md_now_watching))
        NowWatching(watching, onWatch)
        Label(stringResource(R.string.md_what_happened), Modifier.padding(top = 2.dp))
        if (log.isEmpty()) Text(stringResource(R.string.md_log_empty), color = ShashaColors.SportsChannel, style = body(7.5.sp))
        else Column {
            log.take(SHOWN).forEach { l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(momentMinute(l), color = momentColor(l.moment.trigger), modifier = Modifier.width(23.dp), style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp))
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(momentTitle(l), color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp, FontWeight.SemiBold))
                        Text(outcomeText(l), color = ShashaColors.SportsChannel, maxLines = 2, style = body(6.5.sp))
                    }
                }
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(ShashaColors.MatchDayLine))
            }
        }
    }
}

/** The game on screen over the stadium picture (video here arrives with picture-in-picture, M11). */
@Composable
private fun NowWatching(item: GameItem?, onWatch: (GameItem) -> Unit) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    val g = item?.game
    val line = g?.let { "${it.home.name} ${it.homeScore ?: 0} – ${it.awayScore ?: 0} ${it.away.name}" } ?: stringResource(R.string.md_nothing_watching)
    Box(
        Modifier.fillMaxWidth().height(125.dp)
            .then(if (item != null) Modifier.focusRing(interaction, 8.dp, scale = 1.03f) else Modifier)
            .clip(shape)
            .then(if (item != null) Modifier.clickable(interaction, indication = null, role = Role.Button) { onWatch(item) } else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = line },
    ) {
        AsyncImage(
            model = remember { ImageRequest.Builder(context).data(R.drawable.backdrop_stadium).size(520, 250).build() },
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
        )
        Row(
            Modifier.padding(6.dp).background(ShashaColors.VideoChip, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (g?.status == GameStatus.LIVE) Text(stringResource(R.string.home_game_live), color = ShashaColors.FollowKicker, style = body(7.sp, FontWeight.Bold))
            Text(line, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.sp, FontWeight.Bold))
        }
    }
}

private fun body(size: TextUnit, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = BodyFamily, fontWeight = weight, fontSize = size)
