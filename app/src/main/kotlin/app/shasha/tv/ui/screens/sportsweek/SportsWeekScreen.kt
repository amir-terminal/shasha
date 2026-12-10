package app.shasha.tv.ui.screens.sportsweek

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.WeekBoard
import app.shasha.core.sports.WeekClash
import app.shasha.core.sports.WeekDay
import app.shasha.core.sports.WeekEvent
import app.shasha.tv.R
import app.shasha.tv.data.ProgrammeKey
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.live.rememberTimeFormat
import app.shasha.tv.ui.screens.vod.GameItem
import app.shasha.tv.ui.screens.vod.GamePanel
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.util.Locale

/*
 * 6.2 Your week in sport (SportsWeek.dc.html, design px ÷ 2): today and the next six days in seven columns of
 * followed games (gold edge = your team, purple = a followed league), CLASH on your teams' games that start
 * together, and the first clash spelled out at the bottom. OK opens the game panel; Blue = Remind me.
 */

@Composable
fun SportsWeekScreen(
    vm: SportsWeekViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onBack: () -> Unit,
    onChannel: (String) -> Unit,
    onEditProfile: (Long) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val gameDetail by vm.gameDetail.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(settings?.clock ?: ClockFormat.AUTO)
    val clockTime = rememberTimeFormat(settings?.clock ?: ClockFormat.AUTO, withPeriod = true)
    val scope = rememberCoroutineScope()

    var panelGameId by rememberSaveable { mutableStateOf<String?>(null) }
    var returnId by rememberSaveable { mutableStateOf<String?>(null) }
    val returnFocus = remember { FocusRequester() }
    val firstFocus = remember { FocusRequester() }
    var contentFocused by remember { mutableStateOf(false) }
    LaunchedEffect(panelGameId) { panelGameId?.let(vm::loadGame) }
    val panelGame = panelGameId?.let { state.items[it] }?.let { item ->
        gameDetail[item.game.id]?.let { d -> item.copy(game = item.game.copy(events = d.events.ifEmpty { item.game.events }, stats = d.stats.ifEmpty { item.game.stats }, lineups = d.lineups.ifEmpty { item.game.lineups }, clock = d.clock ?: item.game.clock)) } ?: item
    }

    val said by vm.message.collectAsStateWithLifecycle()
    val message = said?.first
    LaunchedEffect(said) { if (said != null) { delay(4_000); vm.clearMessage() } }

    val remindLabel = stringResource(R.string.wk_remind)
    MenuShell(
        // The match panel sits over the rail and hint bar, so its scrim quiets the whole screen.
        overlay = {
            panelGame?.let { g ->
                GamePanel(g, time(g.game.kickoffMs), vm.pausedUntil(g.game.id)?.let(clockTime),
                    onWatch = { c -> panelGameId = null; vm.watchGame(g, c); onChannel(c.channel.key) }, onAllSports = null,
                    onClose = {
                        panelGameId = null
                        scope.launch { delay(32); runCatching { returnFocus.requestFocus() } }
                    })
            }
        },
        active = RailDest.Sports,
        backdrop = PlaceholderArt.backdropFor("sports"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.hint_open)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), remindLabel),
            Hint(HintKey.Pill(stringResource(R.string.key_hold_ok)), stringResource(R.string.hint_options)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        contentStart = 76.dp,
        background = { Scene() },
    ) {
        Column(Modifier.fillMaxSize().padding(top = 18.dp, end = 48.dp, bottom = 12.dp).onFocusChanged { contentFocused = it.hasFocus }) {
            BackLink(if (!state.loading && (state.board?.events ?: 0) == 0) Modifier.focusRequester(firstFocus) else Modifier, onBack)
            val board = state.board
            when {
                state.kids -> Note(stringResource(R.string.sp_kids))
                state.followsNothing -> {
                    Note(stringResource(R.string.wk_follow_nothing))
                    profile?.id?.let { id -> SmallButton(stringResource(R.string.sp_my_sports)) { onEditProfile(id) } }
                }
                state.loading || board == null -> Note(stringResource(R.string.wk_loading))
                else -> {
                    Header(board, state.today)
                    // A fixed slot for what Remind me did, so the week doesn't jump while it shows.
                    Box(Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 11.dp)) {
                        message?.let { m ->
                            Text(stringResource(when (m) { WeekMessage.REMINDER_ON -> R.string.wk_msg_on; WeekMessage.REMINDER_OFF -> R.string.wk_msg_off; WeekMessage.NO_CHANNEL -> R.string.wk_msg_no_channel }),
                                color = ShashaColors.TextSecondary, maxLines = 1, style = body(7.5.sp))
                        }
                    }
                    val firstId = board.days.firstNotNullOfOrNull { d -> d.events.firstOrNull()?.game?.id }
                    Row(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        board.days.forEachIndexed { i, d ->
                            DayColumn(d, i == 0, i in state.outOfPlan, state.items, reminders, time, vm::reminderKey, remindLabel,
                                focusFor = { id -> when (id) { returnId -> Modifier.focusRequester(returnFocus); firstId -> Modifier.focusRequester(firstFocus); else -> Modifier } },
                                onOpen = { item -> returnId = item.game.id; panelGameId = item.game.id },
                                onRemind = vm::toggleReminder,
                                modifier = Modifier.weight(1f))
                        }
                    }
                    board.clashes.firstOrNull { c -> c.games.any { it.status != GameStatus.FINISHED } }?.let { ClashBar(it, time) }
                }
            }
        }
    }
    // First focus: the first game of the week once it is known (the shell may have put focus on the back link
    // while loading); then, coming back from the player, the game that was opened.
    var placed by rememberSaveable { mutableStateOf(false) }
    val hasEvents = (state.board?.events ?: 0) > 0
    LaunchedEffect(state.loading, hasEvents) {
        if (state.loading || panelGameId != null) return@LaunchedEffect
        if (placed && contentFocused) return@LaunchedEffect
        delay(48)
        runCatching { if (returnId != null) returnFocus.requestFocus() else firstFocus.requestFocus() }
        if (hasEvents || !state.loading) placed = hasEvents
    }
}

@Composable
private fun Scene() {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(ShashaColors.Bg)) {
        AsyncImage(
            model = remember { ImageRequest.Builder(context).data(R.drawable.backdrop_stadium).size(960, 540).build() },
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to ShashaColors.WeekScrimTop, .4f to ShashaColors.WeekScrimMid, .7f to ShashaColors.WeekScrimLow, 1f to ShashaColors.Bg)))
    }
}

/** "‹ Sports" (the board's link back; Back does the same). */
@Composable
private fun BackLink(modifier: Modifier, onBack: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Text(
        "‹  " + stringResource(R.string.wk_back), color = ShashaColors.TextSecondary, style = body(8.sp, FontWeight.SemiBold),
        modifier = modifier.focusRing(interaction, 6.dp, scale = 1.05f).clip(RoundedCornerShape(6.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onBack).padding(horizontal = 4.dp, vertical = 3.dp),
    )
}

@Composable
private fun Header(board: WeekBoard, today: LocalDate) {
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val first = today.format(DateTimeFormatter.ofPattern("EEE d", locale)).uppercase(locale)
    val last = today.plusDays(6).format(DateTimeFormatter.ofPattern("EEE d MMM", locale)).uppercase(locale)
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.wk_kicker, first, last), color = ShashaColors.Accent, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.14.em))
            val events = pluralStringResource(R.plurals.wk_events, board.events, board.events)
            val title = if (board.clashes.isEmpty()) events else events + " · " + pluralStringResource(R.plurals.wk_clashes, board.clashes.size, board.clashes.size)
            Text(title, color = ShashaColors.TextPrimary, modifier = Modifier.semantics { heading() },
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = (-0.02).em))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Legend(ShashaColors.Gold, stringResource(R.string.wk_legend_teams))
            Legend(ShashaColors.WeekLeague, stringResource(R.string.wk_legend_leagues))
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
    Text("●", color = color, style = body(7.sp))
    Text(text, color = ShashaColors.TextSecondary, style = body(7.sp))
}

/** One day: its name and date (underlined in blue for today), then its games, scrolling when they don't fit. */
@Composable
private fun DayColumn(
    d: WeekDay, today: Boolean, outOfPlan: Boolean, items: Map<String, GameItem>, reminders: Set<ProgrammeKey>, time: (Long) -> String,
    keyOf: (GameItem) -> ProgrammeKey?, remindLabel: String, focusFor: (String) -> Modifier,
    onOpen: (GameItem) -> Unit, onRemind: (GameItem) -> Unit, modifier: Modifier,
) {
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().drawBehind {
                drawRect(if (today) ShashaColors.Accent else ShashaColors.WeekDayLine, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - 1.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
            }.padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(d.date.dayOfWeek.getDisplayName(DayStyle.SHORT, locale), color = ShashaColors.WeekSub, style = body(7.sp))
            Text("${d.date.dayOfMonth}", color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp))
        }
        if (d.events.isEmpty()) {
            Text(stringResource(if (outOfPlan) R.string.wk_out_of_plan else R.string.wk_nothing), color = ShashaColors.WeekMuted, style = body(7.sp),
                modifier = Modifier.fillMaxWidth().drawBehind {
                    drawRoundRect(ShashaColors.WeekEmptyLine, cornerRadius = CornerRadius(6.dp.toPx()),
                        style = Stroke(0.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))))
                }.padding(7.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        } else Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            d.events.forEach { e ->
                val item = items[e.game.id] ?: GameItem(e.game, emptyList(), e.mine)
                val reminded = keyOf(item)?.let { it in reminders } == true
                EventCard(e, item, reminded, time, remindLabel, onOpen, onRemind, focusFor(e.game.id))
            }
        }
    }
}

@Composable
private fun EventCard(
    e: WeekEvent, item: GameItem, reminded: Boolean, time: (Long) -> String, remindLabel: String,
    onOpen: (GameItem) -> Unit, onRemind: (GameItem) -> Unit, modifier: Modifier = Modifier,
) {
    val g = e.game
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(6.dp)
    val edge = if (e.mine) ShashaColors.Gold else ShashaColors.WeekLeague
    val clock = when (g.status) {
        GameStatus.LIVE -> stringResource(R.string.home_game_live) + " " + (g.clock ?: g.minute?.let { "$it′" }.orEmpty())
        GameStatus.FINISHED -> stringResource(R.string.home_game_ft) + " ${g.homeScore ?: 0}–${g.awayScore ?: 0}"
        GameStatus.SCHEDULED -> time(g.kickoffMs)
    }
    val name = "${g.home.name} ${stringResource(R.string.sp_row_vs)} ${g.away.name}"
    val league = g.competitionId?.let { FollowCatalog.byId(it)?.name } ?: g.competition.substringAfterLast(" · ")
    val sub = if (e.big) "$league · ${stringResource(R.string.wk_big)}" else league
    val clashTag = stringResource(R.string.wk_clash_tag)
    val setLabel = stringResource(R.string.wk_reminder_set)
    Column(
        modifier.remoteOptions(listOf(RemoteOption(remindLabel, colorKey = ColorKey.Blue) { onRemind(item) }))
            .fillMaxWidth().focusRing(interaction, 6.dp, scale = 1.04f).clip(shape).background(ShashaColors.WeekCard)
            .then(if (e.clash) Modifier.border(1.dp, ShashaColors.WeekClashRing, shape) else Modifier)
            .drawBehind { drawRect(edge, size = androidx.compose.ui.geometry.Size(2.5.dp.toPx(), size.height)) }
            .clickable(interaction, indication = null, role = Role.Button) { onOpen(item) }
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(clock, name, sub, clashTag.takeIf { e.clash }, setLabel.takeIf { reminded }).joinToString(", ") }
            .padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(1.5.dp),
    ) {
        Text(clock, color = if (g.status == GameStatus.LIVE) ShashaColors.FollowKicker else ShashaColors.TextPrimary, maxLines = 1,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp))
        Text(name, color = ShashaColors.TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis, style = body(7.5.sp, FontWeight.SemiBold).copy(lineHeight = 9.75.sp))
        Text(sub, color = ShashaColors.WeekSub, maxLines = 2, overflow = TextOverflow.Ellipsis, style = body(6.sp))
        if (reminded) Text(setLabel, color = ShashaColors.Accent, maxLines = 1, style = body(6.sp, FontWeight.SemiBold))
        if (e.clash) Text(clashTag, color = ShashaColors.Bg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 5.5.sp, letterSpacing = 0.06.em),
            modifier = Modifier.padding(top = 1.dp).background(ShashaColors.WeekClash, RoundedCornerShape(2.5.dp)).padding(horizontal = 3.5.dp, vertical = 1.5.dp))
    }
}

/** The first clash ahead, in words (the board's "Plan Multiview" waits for Multiview, M11). */
@Composable
private fun ClashBar(c: WeekClash, time: (Long) -> String) {
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val day = Instant.ofEpochMilli(c.date).atZone(ZoneId.systemDefault()).dayOfWeek.getDisplayName(DayStyle.FULL, locale).uppercase(locale)
    val vs = stringResource(R.string.sp_row_vs)
    val line = if (c.games.size == 2) stringResource(R.string.wk_clash_two, c.games[0].let { "${it.home.name} $vs ${it.away.name}" }, c.games[1].let { "${it.home.name} $vs ${it.away.name}" }, time(c.date))
    else stringResource(R.string.wk_clash_many, c.games.size, time(c.date))
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(9.dp)).background(ShashaColors.WeekClashSoft)
            .border(0.5.dp, ShashaColors.WeekClashLine, RoundedCornerShape(9.dp)).padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Text(stringResource(R.string.wk_clash_on, day), color = ShashaColors.WeekClash, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.12.em))
        Text(line, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.5.sp))
    }
}

@Composable
private fun Note(text: String) = Text(text, color = ShashaColors.TextSecondary, style = body(9.sp), modifier = Modifier.padding(top = 24.dp, bottom = 10.dp))

@Composable
private fun SmallButton(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Text(text, color = ShashaColors.ButtonPrimaryFg, style = body(8.sp, FontWeight.Bold),
        modifier = Modifier.focusRing(interaction, 6.dp, scale = 1.05f).clip(RoundedCornerShape(6.dp))
            .background(ShashaColors.ButtonPrimaryBg).clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp))
}

private fun body(size: TextUnit, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = BodyFamily, fontWeight = weight, fontSize = size)

