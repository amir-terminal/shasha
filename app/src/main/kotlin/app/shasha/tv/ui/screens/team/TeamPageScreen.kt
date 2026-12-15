package app.shasha.tv.ui.screens.team

import app.shasha.core.sports.AlertLevel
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.GameTag
import app.shasha.core.sports.Outcome
import app.shasha.core.sports.StreakKind
import app.shasha.core.sports.TeamResult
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
import app.shasha.tv.ui.screens.sportsweek.WeekMessage
import app.shasha.tv.ui.screens.vod.Crest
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

/*
 * Team page (TeamPage.dc.html, design px ÷ 2): the team's colours behind a big faint crest, the crest, name and
 * league position, the Following pill (alerts) and Alert settings; the next game as a card, what comes after,
 * the last five results and four numbers (form, top scorer, goals, games watched on Shasha).
 */

@Composable
fun TeamPageScreen(
    vm: TeamPageViewModel,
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
    var returnKey by rememberSaveable { mutableStateOf<String?>(null) }
    val returnFocus = remember { FocusRequester() }
    val firstFocus = remember { FocusRequester() }
    // The pills sit top right, away from the card and the back link: ▲ from the card and ▶ from Back go there.
    val pillFocus = remember { FocusRequester() }
    var contentFocused by remember { mutableStateOf(false) }
    LaunchedEffect(panelGameId) { panelGameId?.let(vm::loadGame) }
    val panelGame = panelGameId?.let(vm::item)?.let { item ->
        gameDetail[item.game.id]?.let { d -> item.copy(game = item.game.copy(events = d.events.ifEmpty { item.game.events }, stats = d.stats.ifEmpty { item.game.stats }, lineups = d.lineups.ifEmpty { item.game.lineups }, clock = d.clock ?: item.game.clock)) } ?: item
    }
    fun open(item: GameItem) { returnKey = item.game.id; panelGameId = item.game.id }
    fun focusFor(id: String, first: Boolean) = Modifier.then(if (first) Modifier.focusRequester(firstFocus) else Modifier).then(if (id == returnKey) Modifier.focusRequester(returnFocus) else Modifier)

    val said by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(said) { if (said != null) { delay(4_000); vm.clearMessage() } }

    val teamColor = Color(state.team.color.toInt())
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
            Hint(HintKey.Pill(stringResource(R.string.key_hold_ok)), stringResource(R.string.tm_hint_alerts)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        contentStart = 76.dp,
        background = { Scene(teamColor) { state.athlete?.photoUrl?.let { Headshot(it, 380.dp) } ?: Crest(state.team, 380.dp) } },
    ) {
        Column(Modifier.fillMaxSize().padding(top = 18.dp, end = 48.dp, bottom = 10.dp).onFocusChanged { contentFocused = it.hasFocus }) {
            val toPill = Modifier.focusProperties { right = if (state.kids) FocusRequester.Default else pillFocus }
            BackLink((if (state.summary?.next == null) Modifier.focusRequester(firstFocus) else Modifier).then(toPill), onBack)
            Header(state, vm, pillFocus, onAlertSettings = profile?.id?.let { id -> { onEditProfile(id) } })
            if (state.kids) {
                Text(stringResource(R.string.sp_kids), color = ShashaColors.TextSecondary, style = body(9.sp), modifier = Modifier.padding(top = 20.dp))
                return@Column
            }
            val summary = state.summary
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.width(430.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val next = summary?.next?.let { state.items[it.id] ?: GameItem(it, emptyList(), true) }
                    if (next != null) {
                        NextCard(next, state, reminders, time, remindLabel, vm::reminderKey, focusFor(next.game.id, true).focusProperties { up = pillFocus }, onOpen = ::open, onRemind = vm::toggleReminder)
                    } else if (state.athlete?.fight != null) FightCard(state.athlete?.fight!!)
                    else EmptyCard(if (state.loading) stringResource(R.string.tm_loading) else stringResource(R.string.tm_no_next))
                    Box(Modifier.heightIn(min = 10.dp)) {
                        said?.first?.let { m ->
                            Text(stringResource(when (m) { WeekMessage.REMINDER_ON -> R.string.wk_msg_on; WeekMessage.REMINDER_OFF -> R.string.wk_msg_off; WeekMessage.NO_CHANNEL -> R.string.wk_msg_no_channel }),
                                color = ShashaColors.TextSecondary, maxLines = 1, style = body(7.sp))
                        }
                    }
                }
                ComingUp(state, reminders, time, remindLabel, vm, Modifier.weight(1f), ::focusFor, onOpen = ::open)
            }
            state.athlete?.let { AthleteFacts(it, Modifier.padding(top = 10.dp)) }
            // A person's page: their profile stands in for the table, scorers and goals; recent results only when there are some.
            if (!state.person || state.summary?.results.orEmpty().isNotEmpty()) Results(state, Modifier.padding(top = 10.dp))
            if (!state.person) Stats(state, Modifier.padding(top = 14.dp))
        }
    }
    // First focus: the next game (drawn with the ring on the board), else Back; then what opened the panel.
    var placed by rememberSaveable { mutableStateOf(false) }
    val hasNext = state.summary?.next != null
    LaunchedEffect(state.loading, hasNext) {
        if (state.loading || panelGameId != null) return@LaunchedEffect
        if (placed && contentFocused) return@LaunchedEffect
        delay(48)
        runCatching { if (returnKey != null) returnFocus.requestFocus() else firstFocus.requestFocus() }
        placed = true
    }
}

/** The team's colour washed into the dark, its crest large and faint top right, a stripe along the top. */
@Composable
private fun Scene(team: Color, crest: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(ShashaColors.Bg)) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(
            0f to lerp(ShashaColors.Bg, team, 0.16f), 0.4f to lerp(ShashaColors.Bg, team, 0.2f), 1f to ShashaColors.Bg,
            start = androidx.compose.ui.geometry.Offset.Zero, end = androidx.compose.ui.geometry.Offset(1920f, 1300f),
        )))
        Box(Modifier.align(Alignment.TopEnd).offset(x = 60.dp, y = (-40).dp).alpha(0.08f)) { crest() }
        Box(Modifier.fillMaxWidth().height(3.dp).background(Brush.horizontalGradient(listOf(team, ShashaColors.Gold, team))))
    }
}

@Composable
private fun BackLink(modifier: Modifier, onBack: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Text(
        "‹  " + stringResource(R.string.wk_back), color = ShashaColors.TextSecondary, style = body(8.sp, FontWeight.SemiBold),
        modifier = modifier.focusRing(interaction, 6.dp, scale = 1.05f).clip(RoundedCornerShape(6.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onBack).padding(horizontal = 4.dp, vertical = 3.dp),
    )
}

/** Crest, "YOUR TEAM · PINNED", name, "La Liga · 1st · 41 pts · ground", and the two pills. */
@Composable
private fun Header(state: TeamUiState, vm: TeamPageViewModel, pillFocus: FocusRequester, onAlertSettings: (() -> Unit)?) {
    val f = state.follow
    val kicker = when {
        f != null && f.pinned -> stringResource(if (state.person) R.string.ath_yours_pinned else R.string.tm_yours_pinned)
        f != null -> stringResource(if (state.person) R.string.ath_yours else R.string.tm_yours)
        else -> state.leagueName?.uppercase() ?: state.sport?.let { stringResource(app.shasha.tv.ui.screens.vod.sportName(it)).uppercase() }
    }
    val ordinal = booleanResource(R.bool.tm_rank_ordinal)
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val a = state.athlete
    val sub = if (a != null) listOfNotNull(
        a.nickname?.let { "“$it”" }, a.division ?: state.leagueName, a.country, a.age?.let { pluralStringResource(R.plurals.ath_age, it, it) },
    ).joinToString(" · ") else listOfNotNull(
        state.leagueName,
        state.row?.let { r -> stringResource(R.string.tm_rank, if (ordinal) ordinalOf(r.rank, locale) else r.rank.toString()) },
        state.row?.let { r -> pluralStringResource(R.plurals.tm_points, r.points, r.points) },
        state.summary?.venue,
    ).joinToString(" · ")
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (a?.photoUrl != null) Headshot(a.photoUrl!!, 62.dp, framed = true) else Crest(state.team, 62.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (kicker != null) Text(kicker, color = ShashaColors.Gold, maxLines = 1,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.14.em))
            Text(state.team.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 32.sp, letterSpacing = (-0.02).em))
            if (sub.isNotEmpty()) Text(sub, color = ShashaColors.TeamSub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(9.sp))
        }
        if (!state.kids) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            FollowPill(state, vm, Modifier.focusRequester(pillFocus))
            if (onAlertSettings != null) Pill(stringResource(R.string.tm_alert_settings), gold = false, onClick = onAlertSettings)
        }
    }
}

@Composable
private fun FollowPill(state: TeamUiState, vm: TeamPageViewModel, modifier: Modifier) {
    val level = state.alertLevel
    val label = if (level == null) stringResource(R.string.tm_follow) else stringResource(R.string.tm_following, stringResource(alertLabel(level)))
    val options = buildList {
        add(RemoteOption(stringResource(R.string.tm_alerts_goals_opt)) { vm.setAlerts(AlertLevel.GOALS) })
        add(RemoteOption(stringResource(R.string.tm_alerts_ft_opt)) { vm.setAlerts(AlertLevel.FULL_TIME) })
        add(RemoteOption(stringResource(R.string.tm_alerts_off_opt)) { vm.setAlerts(AlertLevel.OFF) })
        if (state.follow != null) {
            if (state.follow.pinned) add(RemoteOption(stringResource(R.string.tm_unpin)) { vm.setPinned(false) })
            else add(RemoteOption(stringResource(R.string.tm_pin)) { vm.setPinned(true) })
            add(RemoteOption(stringResource(R.string.tm_unfollow)) { vm.unfollow() })
        }
    }
    Pill(label, gold = level != null, check = level != null, modifier = modifier.remoteOptions(options), onClick = vm::cycleAlerts)
}

private fun alertLabel(l: AlertLevel) = when (l) {
    AlertLevel.GOALS -> R.string.tm_alerts_goals
    AlertLevel.FULL_TIME -> R.string.tm_alerts_ft
    AlertLevel.OFF -> R.string.tm_alerts_off
}

@Composable
private fun Pill(text: String, gold: Boolean, modifier: Modifier = Modifier, check: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    Row(
        modifier.focusRing(interaction, 50.dp, scale = 1.05f).clip(shape)
            .background(if (gold) ShashaColors.TeamFollow else ShashaColors.White10)
            .then(if (gold) Modifier.border(0.5.dp, ShashaColors.TeamFollowLine, shape) else Modifier)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = text }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (check) Text("✓", color = ShashaColors.LeagueFollowText, style = body(8.sp, FontWeight.Bold))
        Text(text, color = if (gold) ShashaColors.LeagueFollowText else ShashaColors.TextPrimary, maxLines = 1, style = body(8.sp, FontWeight.SemiBold))
    }
}

/** "NEXT · TONIGHT 21:00 · IN 14 MIN", "vs Barcelona", "El Clásico · Sport 1 HD · 1st vs 2nd" over the stadium. */
@Composable
private fun NextCard(
    item: GameItem, state: TeamUiState, reminders: Set<ProgrammeKey>, time: (Long) -> String, remindLabel: String,
    keyOf: (GameItem) -> ProgrammeKey?, modifier: Modifier, onOpen: (GameItem) -> Unit, onRemind: (GameItem) -> Unit,
) {
    val g = item.game
    val home = g.home.id == state.team.id
    val opponent = if (home) g.away else g.home
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(11.dp)
    val context = LocalContext.current
    val kicker = nextKicker(g, time)
    val title = stringResource(if (home) R.string.tm_vs else R.string.tm_at, opponent.name)
    val reminded = keyOf(item)?.let { it in reminders } == true
    val sub = listOfNotNull(
        g.tags.firstOrNull()?.let { stringResource(tagLabel(it)) },
        item.best?.channel?.name ?: stringResource(R.string.sr_no_channel),
        stringResource(R.string.wk_reminder_set).takeIf { reminded },
    ).joinToString(" · ")
    Row(
        modifier.remoteOptions(if (g.status == GameStatus.SCHEDULED) listOf(RemoteOption(remindLabel, colorKey = ColorKey.Blue) { onRemind(item) }) else emptyList())
            .fillMaxWidth().height(100.dp).focusRing(interaction, 11.dp, scale = 1.02f).clip(shape)
            .clickable(interaction, indication = null, role = Role.Button) { onOpen(item) }
            .semantics(mergeDescendants = true) { contentDescription = "$kicker, $title, $sub" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = remember { ImageRequest.Builder(context).data(R.drawable.backdrop_stadium).size(860, 200).build() },
                contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(ShashaColors.TeamCardScrim, ShashaColors.TeamCardScrimEnd))))
            Row(Modifier.fillMaxSize().padding(horizontal = 17.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                Crest(state.team, 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(kicker, color = if (g.status == GameStatus.LIVE) ShashaColors.FollowKicker else ShashaColors.Gold, maxLines = 1,
                        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.12.em))
                    // The team's goals first, as on the result cards.
                    val (mine, theirs) = if (home) (g.homeScore ?: 0) to (g.awayScore ?: 0) else (g.awayScore ?: 0) to (g.homeScore ?: 0)
                    val score = if (g.status == GameStatus.SCHEDULED) "" else "  $mine–$theirs"
                    Text(title + score, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp))
                    Text(sub, color = ShashaColors.TeamSub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.5.sp))
                }
                Crest(opponent, 40.dp)
            }
        }
    }
}

@Composable
private fun nextKicker(g: Game, time: (Long) -> String): String {
    if (g.status == GameStatus.LIVE) return listOfNotNull(stringResource(R.string.home_game_live), g.clock ?: g.minute?.let { "$it′" }).joinToString(" · ").uppercase()
    val zone = ZoneId.systemDefault()
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val date = Instant.ofEpochMilli(g.kickoffMs).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    val day = when (date) {
        today -> stringResource(R.string.tm_tonight)
        today.plusDays(1) -> stringResource(R.string.tm_tomorrow)
        else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
    }
    val mins = ((g.kickoffMs - System.currentTimeMillis()) / 60_000L).toInt()
    val inMin = if (mins in 1..59) pluralStringResource(R.plurals.tm_in_min, mins, mins) else null
    return listOfNotNull(stringResource(R.string.tm_next), "$day ${time(g.kickoffMs)}", inMin).joinToString(" · ").uppercase(locale)
}

private fun tagLabel(t: GameTag) = when (t) {
    GameTag.DERBY -> R.string.tm_tag_derby
    GameTag.FINAL -> R.string.tm_tag_final
    GameTag.TITLE_FIGHT -> R.string.tm_tag_title
    GameTag.KNOCKOUT -> R.string.tm_tag_knockout
}

@Composable
private fun EmptyCard(text: String) {
    Box(Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(11.dp)).background(ShashaColors.TeamTile).border(0.5.dp, ShashaColors.LeagueFixtureLine, RoundedCornerShape(11.dp)).padding(17.dp),
        contentAlignment = Alignment.CenterStart) {
        Text(text, color = ShashaColors.TextSecondary, style = body(8.5.sp))
    }
}

/** COMING UP: date, "vs Juventus" / "at Sevilla", the competition in its colour. */
@Composable
private fun ComingUp(
    state: TeamUiState, reminders: Set<ProgrammeKey>, time: (Long) -> String, remindLabel: String, vm: TeamPageViewModel, modifier: Modifier,
    focusFor: (String, Boolean) -> Modifier, onOpen: (GameItem) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(stringResource(R.string.tm_coming_up), color = ShashaColors.LeagueKicker, modifier = Modifier.semantics { heading() },
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.12.em))
        val list = state.summary?.comingUp.orEmpty()
        if (list.isEmpty()) {
            Text(stringResource(when {
                state.loading -> R.string.tm_loading
                state.notInPlan != null || state.partial -> R.string.tm_coming_plan
                else -> R.string.tm_coming_none
            }), color = ShashaColors.TextSecondary, style = body(7.5.sp))
        }
        val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
        list.forEach { g ->
            val item = state.items[g.id] ?: GameItem(g, emptyList(), true)
            val home = g.home.id == state.team.id
            val interaction = remember { MutableInteractionSource() }
            val shape = RoundedCornerShape(6.dp)
            val date = Instant.ofEpochMilli(g.kickoffMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
            val title = stringResource(if (home) R.string.tm_vs else R.string.tm_at, (if (home) g.away else g.home).name)
            val comp = FollowCatalog.byId(g.competitionId ?: "")
            val label = (comp?.name ?: g.competition.substringAfterLast(" · ")).uppercase(locale)
            val color = comp?.let { Color(it.accent.toInt()) } ?: ShashaColors.Accent
            val reminded = vm.reminderKey(item)?.let { it in reminders } == true
            Row(
                focusFor(g.id, false).remoteOptions(listOf(RemoteOption(remindLabel, colorKey = ColorKey.Blue) { vm.toggleReminder(item) }))
                    .fillMaxWidth().focusRing(interaction, 6.dp, scale = 1.03f).clip(shape).background(ShashaColors.TeamTile)
                    .border(0.5.dp, ShashaColors.LeagueFixtureLine, shape)
                    .clickable(interaction, indication = null, role = Role.Button) { onOpen(item) }
                    .semantics(mergeDescendants = true) { contentDescription = "$date ${time(g.kickoffMs)}, $title, $label" }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(date, color = ShashaColors.TeamSub, maxLines = 1, softWrap = false, modifier = Modifier.width(60.dp), style = body(7.5.sp))
                Text(title + if (reminded) "  ·  " + stringResource(R.string.wk_reminder_set) else "", color = ShashaColors.TextPrimary, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = body(8.5.sp, FontWeight.SemiBold))
                Text(label, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.width(90.dp),
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.06.em))
            }
        }
    }
}

/** Recent results: five cards, newest first, each with W/D/L, the opponent and the score from the team's side. */
@Composable
private fun Results(state: TeamUiState, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(stringResource(R.string.tm_recent), color = ShashaColors.TextPrimary, modifier = Modifier.semantics { heading() }, style = body(11.sp, FontWeight.Bold))
            val note = when {
                state.notInPlan?.let { it.fromSeason != null && it.toSeason != null } == true ->
                    stringResource(R.string.tm_recent_plan, state.notInPlan!!.fromSeason!!, state.notInPlan.toSeason!!)
                state.notInPlan != null -> stringResource(R.string.tm_recent_plan_plain)
                state.partial && !state.loading -> stringResource(R.string.tm_recent_partial)
                else -> null
            }
            if (note != null) Text(note, color = ShashaColors.WeekSub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.sp))
        }
        val results = state.summary?.results.orEmpty()
        if (results.isEmpty()) {
            Text(stringResource(if (state.loading) R.string.tm_loading else R.string.tm_no_results), color = ShashaColors.TextSecondary, style = body(7.5.sp))
            return@Column
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            results.forEach { ResultCard(it, Modifier.weight(1f)) }
            repeat(5 - results.size) { Box(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun ResultCard(r: TeamResult, modifier: Modifier) {
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val date = Instant.ofEpochMilli(r.game.kickoffMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
    val title = stringResource(if (r.home) R.string.tm_vs else R.string.tm_at, r.opponent.name)
    val (letter, color) = outcome(r.outcome)
    val comp = FollowCatalog.byId(r.game.competitionId ?: "")?.name ?: r.game.competition.substringAfterLast(" · ")
    Column(
        modifier.clip(RoundedCornerShape(7.dp)).background(ShashaColors.TeamTile).border(0.5.dp, ShashaColors.LeagueFixtureLine, RoundedCornerShape(7.dp))
            .semantics(mergeDescendants = true) { }.padding(horizontal = 8.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(date, color = ShashaColors.WeekSub, maxLines = 1, modifier = Modifier.weight(1f), style = body(6.5.sp))
            Text(letter, color = ShashaColors.Bg, style = body(6.sp, FontWeight.Bold),
                modifier = Modifier.background(color, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.5.dp))
        }
        Text(title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.5.sp, FontWeight.SemiBold))
        Text("${r.goalsFor}–${r.goalsAgainst}", color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp))
        Text(comp, color = ShashaColors.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(6.5.sp))
    }
}

@Composable
private fun outcome(o: Outcome): Pair<String, Color> = when (o) {
    Outcome.WIN -> stringResource(R.string.tm_w) to ShashaColors.LeagueWin
    Outcome.DRAW -> stringResource(R.string.tm_d) to ShashaColors.LeagueDraw
    Outcome.LOSS -> stringResource(R.string.tm_l) to ShashaColors.LeagueLoss
}

/** FORM, TOP SCORER, GOALS, YOU WATCHED. */
@Composable
private fun Stats(state: TeamUiState, modifier: Modifier) {
    val s = state.summary
    val form = s?.form.orEmpty().map { outcome(it).first }.joinToString(" ").ifEmpty { "—" }
    val streak = when (s?.streak) {
        StreakKind.WINS -> pluralStringResource(R.plurals.tm_streak_wins, s.streakLength, s.streakLength)
        StreakKind.UNBEATEN -> pluralStringResource(R.plurals.tm_streak_unbeaten, s.streakLength, s.streakLength)
        StreakKind.LOSSES -> pluralStringResource(R.plurals.tm_streak_losses, s.streakLength, s.streakLength)
        StreakKind.WINLESS -> pluralStringResource(R.plurals.tm_streak_winless, s.streakLength, s.streakLength)
        else -> stringResource(R.string.tm_form_sub)
    }
    val scorer = state.topScorer?.let { "${it.name} · ${it.goals}" } ?: "—"
    val scorerSub = when {
        state.topScorer != null -> stringResource(R.string.tm_scorer_sub)
        state.notInPlan != null -> stringResource(R.string.lg_not_in_plan_short)
        state.scorersKnown -> stringResource(R.string.tm_scorer_none)
        else -> stringResource(R.string.tm_scorer_unknown)
    }
    val goals = if (s == null || s.played == 0) "—" else "${s.goalsFor} · ${s.goalsAgainst}"
    val goalsSub = if (state.partial || state.notInPlan != null) stringResource(R.string.tm_goals_sub_recent) else stringResource(R.string.tm_goals_sub)
    val watched = pluralStringResource(R.plurals.tm_watched, state.watched, state.watched)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        StatTile(stringResource(R.string.tm_stat_form), form, streak, Modifier.weight(1f))
        StatTile(stringResource(R.string.tm_stat_scorer), scorer, scorerSub, Modifier.weight(1f))
        StatTile(stringResource(R.string.tm_stat_goals), goals, goalsSub, Modifier.weight(1f))
        StatTile(stringResource(R.string.tm_stat_watched), watched, stringResource(R.string.tm_watched_sub), Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(kicker: String, value: String, sub: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(7.dp)).background(ShashaColors.TeamTile).border(0.5.dp, ShashaColors.LeagueFixtureLine, RoundedCornerShape(7.dp))
            .semantics(mergeDescendants = true) { }.padding(horizontal = 9.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(kicker, color = ShashaColors.LeagueKicker, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.12.em))
        Text(value, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp))
        Text(sub, color = ShashaColors.WeekSub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.sp))
    }
}

/** "1st", "2nd", "23rd" (English rules; other languages use the plain number). */
private fun ordinalOf(n: Int, locale: java.util.Locale): String =
    runCatching { android.icu.text.MessageFormat("{0,ordinal}", locale).format(arrayOf<Any>(n)) }.getOrDefault(n.toString())

private fun body(size: TextUnit, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = BodyFamily, fontWeight = weight, fontSize = size)

/** The provider's photo of a fighter, player, driver or golfer, sized to its slot; nothing while it loads or fails. */
@Composable
internal fun Headshot(url: String, size: androidx.compose.ui.unit.Dp, framed: Boolean = false, round: Boolean = false) {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val shape = if (round) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(if (framed) 10.dp else 0.dp)
    coil3.compose.AsyncImage(
        model = coil3.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current).data(url).size(px, px)
            .precision(coil3.size.Precision.INEXACT).build(),
        contentDescription = null,
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = Modifier.size(size).clip(shape).then(
            if (framed || round) Modifier.background(ShashaColors.White10).border(0.5.dp, ShashaColors.White12, shape)
            // Large behind the page: fade out downwards so the photo has no hard bottom edge (an alpha mask, not a colour).
            else Modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.55f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            }
        ),
    )
}

/** Record, KO and submission wins, height, reach, stance and gym: whatever the provider has for this person. */
@Composable
private fun AthleteFacts(a: app.shasha.core.sports.Athlete, modifier: Modifier) {
    val facts = listOfNotNull(
        a.belts.firstOrNull()?.let { R.string.ath_belt to it },
        a.record?.let { R.string.ath_record to it },
        a.koWins?.let { R.string.ath_ko to it.toString() },
        a.subWins?.let { R.string.ath_sub to it.toString() },
        a.height?.let { R.string.ath_height to it },
        a.reach?.let { R.string.ath_reach to it },
        a.stance?.let { R.string.ath_stance to it },
        a.gym?.let { R.string.ath_gym to it },
    )
    if (facts.isEmpty()) return
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        facts.forEach { (label, value) ->
            Column(Modifier.background(ShashaColors.White10, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 6.dp)
                .semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(label).uppercase(), color = ShashaColors.TeamSub, maxLines = 1,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.12.em))
                Text(value, color = ShashaColors.TextPrimary, maxLines = 1, style = body(9.sp, FontWeight.Bold))
            }
        }
    }
}

/** "LAST FIGHT · 15 AUG 2026 · UFC 330", "Won vs Ian Machado Garry", "U Dec · Round 5 · UFC Welterweight Title", the opponent's photo. */
@Composable
private fun FightCard(f: app.shasha.core.sports.AthleteFight) {
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val date = f.startMs?.let { ms ->
        java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern(if (f.next) "EEE d MMM" else "d MMM yyyy", locale))
    }
    val kicker = listOfNotNull(stringResource(if (f.next) R.string.ath_next_fight else R.string.ath_last_fight), date, f.card).joinToString(" · ").uppercase(locale)
    val who = f.opponent ?: "—"
    val title = when (f.result) {
        "W" -> stringResource(R.string.ath_won, who)
        "L" -> stringResource(R.string.ath_lost, who)
        "D" -> stringResource(R.string.ath_draw, who)
        else -> stringResource(R.string.tm_vs, who)
    }
    val sub = listOfNotNull(f.method, f.round?.let { stringResource(R.string.ath_round, it) }, f.title).joinToString(" · ")
    val accent = when (f.result) { "W" -> ShashaColors.Gold; "L" -> ShashaColors.TextSecondary; else -> ShashaColors.LeagueKicker }
    Row(
        Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(11.dp)).background(ShashaColors.TeamTile)
            .border(0.5.dp, ShashaColors.LeagueFixtureLine, RoundedCornerShape(11.dp)).semantics(mergeDescendants = true) {}.padding(horizontal = 17.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(kicker, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.14.em))
            Text(title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp))
            if (sub.isNotEmpty()) Text(sub, color = ShashaColors.TeamSub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp))
        }
        f.opponentPhotoUrl?.let { Headshot(it, 66.dp, framed = true) }
    }
}
