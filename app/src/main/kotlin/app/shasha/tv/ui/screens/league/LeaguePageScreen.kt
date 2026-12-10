package app.shasha.tv.ui.screens.league

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import app.shasha.core.sports.EventImportance
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.FollowMode
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.LeagueAnswer
import app.shasha.core.sports.Scorer
import app.shasha.core.sports.Seasons
import app.shasha.core.sports.TableRow
import app.shasha.core.sports.TableZone
import app.shasha.tv.R
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.RemoteAction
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
import app.shasha.tv.ui.screens.vod.Crest
import app.shasha.tv.ui.screens.vod.GameItem
import app.shasha.tv.ui.screens.vod.GamePanel
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle as DayStyle

/*
 * League page (LeaguePage.dc.html, design px ÷ 2): the league's tile and name with the follow pill, the table on
 * the left (zones by rank colour, your teams in gold, last five results), and on the right the matchday's games
 * with their channels and the top scorers. CH± changes matchday; OK on a game or a team's row opens the game.
 */

@Composable
fun LeaguePageScreen(
    vm: LeaguePageViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onBack: () -> Unit,
    onChannel: (String) -> Unit,
    /** Team page, for a row of the table. */
    onTeam: (app.shasha.core.sports.Team) -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val gameDetail by vm.gameDetail.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(settings?.clock ?: ClockFormat.AUTO)
    val clockTime = rememberTimeFormat(settings?.clock ?: ClockFormat.AUTO, withPeriod = true)
    val scope = rememberCoroutineScope()

    var panelGameId by rememberSaveable { mutableStateOf<String?>(null) }
    var returnKey by rememberSaveable { mutableStateOf<String?>(null) }
    val returnFocus = remember { FocusRequester() }
    val firstFocus = remember { FocusRequester() }
    var contentFocused by remember { mutableStateOf(false) }
    LaunchedEffect(panelGameId) { panelGameId?.let(vm::loadGame) }
    val panelGame = panelGameId?.let(vm::item)?.let { item ->
        gameDetail[item.game.id]?.let { d -> item.copy(game = item.game.copy(events = d.events.ifEmpty { item.game.events }, stats = d.stats.ifEmpty { item.game.stats }, lineups = d.lineups.ifEmpty { item.game.lineups }, clock = d.clock ?: item.game.clock)) } ?: item
    }
    fun open(item: GameItem, key: String) { returnKey = key; panelGameId = item.game.id }
    fun returnMod(key: String) = if (key == returnKey) Modifier.focusRequester(returnFocus) else Modifier


    val prevLabel = stringResource(R.string.lg_prev)
    val nextLabel = stringResource(R.string.lg_next)
    RemoteActions(
        options = if (state.rounds.isEmpty() || state.recent) emptyList() else listOf(
            RemoteOption(prevLabel) { vm.round(-1) },
            RemoteOption(nextLabel) { vm.round(1) },
        ),
        onAction = { a -> if (a is RemoteAction.Channel) { vm.round(a.delta); true } else false },
    )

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
        hints = listOfNotNull(
            Hint(HintKey.Ok, stringResource(R.string.hint_open)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            // Only when there are matchdays to step through.
            if (state.rounds.size > 1 && !state.recent) Hint(HintKey.Pill("CH ±"), stringResource(R.string.lg_hint_matchday)) else null,
            Hint(HintKey.Pill(stringResource(R.string.key_hold_ok)), stringResource(R.string.lg_hint_follow)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        contentStart = 76.dp,
        background = {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ShashaColors.LeagueBgTop, ShashaColors.Bg))))
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(ShashaColors.LeagueGlow, Color.Transparent), center = androidx.compose.ui.geometry.Offset(1536f, -108f), radius = 1300f)))
        },
    ) {
        Column(Modifier.fillMaxSize().padding(top = 18.dp, end = 48.dp, bottom = 10.dp).onFocusChanged { contentFocused = it.hasFocus }) {
            BackLink(if (state.table !is LeagueAnswer.Ok && state.fixtures.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier, onBack)
            Header(state, vm)
            if (state.kids) {
                Text(stringResource(R.string.sp_kids), color = ShashaColors.TextSecondary, style = body(9.sp), modifier = Modifier.padding(top = 20.dp))
                return@Column
            }
            Row(Modifier.fillMaxSize().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Table(state, Modifier.weight(1f).fillMaxSize(),
                    first = firstFocus.takeIf { state.table is LeagueAnswer.Ok }, returnMod = ::returnMod,
                    onRow = { r -> returnKey = "row:" + r.team.id; onTeam(r.team) })
                Aside(state, vm, time, Modifier.width(280.dp).fillMaxSize(),
                    first = firstFocus.takeIf { state.table !is LeagueAnswer.Ok && state.fixtures.isNotEmpty() }, returnMod = ::returnMod,
                    onOpen = { open(it, "fx:" + it.game.id) })
            }
        }
    }
    // First focus: the table's first row (drawn with the ring on the board), else the first game, else Back; then,
    // coming back from the player, what opened the game.
    var placed by rememberSaveable { mutableStateOf(false) }
    val tableReady = state.table is LeagueAnswer.Ok
    val hasFixtures = state.fixtures.isNotEmpty()
    LaunchedEffect(tableReady, hasFixtures) {
        if (panelGameId != null) return@LaunchedEffect
        if (placed && contentFocused) return@LaunchedEffect
        delay(48)
        runCatching { if (returnKey != null) returnFocus.requestFocus() else firstFocus.requestFocus() }
        placed = tableReady || hasFixtures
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

/** Tile, name, "Spain · 2025/26 · Matchday 17 of 38" and the follow pill. */
@Composable
private fun Header(state: LeagueUiState, vm: LeaguePageViewModel) {
    val matchday = state.currentRound?.let(FollowCatalog::matchday)
    val total = state.rounds.mapNotNull(FollowCatalog::matchday).maxOrNull()
    val sub = listOfNotNull(
        state.detail,
        state.season?.let { Seasons.label(state.competitionId, it) },
        when {
            matchday != null && total != null -> stringResource(R.string.lg_matchday_of, matchday, total)
            matchday != null -> stringResource(R.string.mn_matchday, matchday)
            else -> state.currentRound?.let { roundLabel(it) }
        },
    ).joinToString(" · ")
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(Color(state.color.toInt())), contentAlignment = Alignment.Center) {
            Text(state.short.ifEmpty { state.name.take(2).uppercase() }, color = Color(state.ink.toInt()),
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(state.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-0.02).em))
            if (sub.isNotEmpty()) Text(sub, color = ShashaColors.TextSecondary, maxLines = 1, style = body(8.5.sp))
        }
        if (!state.kids) FollowPill(state.follow, vm)
    }
}

@Composable
private fun FollowPill(mode: FollowMode?, vm: LeaguePageViewModel) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    val label = if (mode == null) stringResource(R.string.lg_follow) else stringResource(R.string.lg_following, modeLabel(mode))
    val all = stringResource(R.string.lg_mode_all_opt)
    val big = stringResource(R.string.lg_mode_big_opt)
    val mine = stringResource(R.string.lg_mode_mine_opt)
    val stop = stringResource(R.string.lg_stop)
    val options = listOfNotNull(
        RemoteOption(all) { vm.setFollow(FollowMode.ALL) },
        RemoteOption(big) { vm.setFollow(FollowMode.BIG_ONLY) },
        RemoteOption(mine) { vm.setFollow(FollowMode.MY_TEAMS) },
        if (mode != null) RemoteOption(stop) { vm.setFollow(null) } else null,
    )
    Row(
        Modifier.remoteOptions(options).focusRing(interaction, 50.dp, scale = 1.05f).clip(shape)
            .background(if (mode == null) ShashaColors.LeagueFixture else ShashaColors.GoldSoft)
            .border(0.5.dp, if (mode == null) ShashaColors.LeagueFixtureLine else ShashaColors.LeagueFollowLine, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = vm::cycleFollow)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(label, color = if (mode == null) ShashaColors.TextPrimary else ShashaColors.LeagueFollowText, maxLines = 1, style = body(8.sp, FontWeight.SemiBold))
        Text("›", color = if (mode == null) ShashaColors.TextPrimary else ShashaColors.LeagueFollowText, style = body(9.sp, FontWeight.Bold))
    }
}

@Composable
private fun modeLabel(m: FollowMode) = stringResource(when (m) {
    FollowMode.ALL -> R.string.lg_mode_all
    FollowMode.BIG_ONLY -> R.string.lg_mode_big
    FollowMode.MY_TEAMS -> R.string.lg_mode_mine
})

private val COLS = listOf(22.dp, null, 25.dp, 25.dp, 25.dp, 25.dp, 32.dp, 32.dp, 75.dp)

@Composable
private fun Table(
    state: LeagueUiState, modifier: Modifier, first: FocusRequester?,
    returnMod: (String) -> Modifier, onRow: (TableRow) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        when (val t = state.table) {
            null -> Note(stringResource(R.string.lg_table_loading))
            is LeagueAnswer.NotInPlan -> PlanBox(t, state)
            LeagueAnswer.Unavailable -> Note(stringResource(if (state.competitionId.startsWith("soccer/")) R.string.lg_table_unavailable else R.string.lg_table_none))
            is LeagueAnswer.Ok -> if (t.value.isEmpty()) Note(stringResource(R.string.lg_table_empty)) else {
                val cols = listOf("#", stringResource(R.string.lg_col_team), stringResource(R.string.lg_col_p), stringResource(R.string.lg_col_w),
                    stringResource(R.string.lg_col_d), stringResource(R.string.lg_col_l), stringResource(R.string.lg_col_gd), stringResource(R.string.lg_col_pts), stringResource(R.string.lg_col_form))
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    cols.forEachIndexed { i, c ->
                        val w = COLS[i]
                        Text(c, color = ShashaColors.WeekMuted, maxLines = 1, modifier = if (w == null) Modifier.weight(1f) else Modifier.width(w),
                            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.08.em))
                    }
                }
                val list = rememberLazyListState()
                val groups = t.value.mapNotNull { it.group }.distinct()
                LazyColumn(state = list, modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    t.value.groupBy { it.group }.forEach { (group, rows) ->
                        if (groups.size > 1 && group != null) item(key = "g:$group") {
                            Text(group.uppercase(), color = ShashaColors.LeagueKicker, modifier = Modifier.padding(start = 8.dp, top = 5.dp, bottom = 1.dp).semantics { heading() },
                                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.12.em))
                        }
                        items(rows, key = { "r:${it.group}:${it.team.id}" }) { r ->
                            val idx = t.value.indexOf(r)
                            val focus = if (idx == 0 && first != null) Modifier.focusRequester(first) else Modifier
                            TableLine(r, idx, r.team.id in state.myTeams, focus.then(returnMod("row:" + r.team.id))) { onRow(r) }
                        }
                    }
                }
                val shown by remember(list) { derivedStateOf { list.layoutInfo.visibleItemsInfo.let { v -> (v.firstOrNull()?.index ?: 0) to (v.lastOrNull()?.index ?: 0) } } }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = 2.dp).heightIn(min = 10.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    t.value.mapNotNull { it.zone }.filter { it != TableZone.OTHER }.distinct().sortedBy { it.ordinal }.forEach { z ->
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("●", color = zoneColor(z), style = body(6.5.sp))
                            Text(zoneLabel(z), color = ShashaColors.WeekSub, maxLines = 1, style = body(6.5.sp))
                        }
                    }
                    val total = t.value.size
                    val (a, b) = shown
                    if (groups.size <= 1 && b + 1 < total) Text(stringResource(R.string.lg_showing, a + 1, b + 1, total), color = ShashaColors.WeekSub, maxLines = 1, style = body(6.5.sp))
                }
            }
        }
    }
}

@Composable
private fun TableLine(r: TableRow, index: Int, mine: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(5.dp)
    val yours = stringResource(R.string.lg_yours)
    val gd = if (r.goalDiff > 0) "+${r.goalDiff}" else "${r.goalDiff}"
    val desc = stringResource(R.string.lg_row_desc, r.rank, r.team.name, r.played, r.points, gd, r.form)
    Row(
        modifier.fillMaxWidth().focusRing(interaction, 5.dp, scale = 1.02f).clip(shape)
            .background(if (mine) ShashaColors.LeagueMine else if (index % 2 == 1) ShashaColors.LeagueRowAlt else ShashaColors.LeagueRow)
            .then(if (mine) Modifier.border(1.dp, ShashaColors.LeagueMineLine, shape) else Modifier)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = if (mine) "$desc, $yours" else desc }
            .padding(horizontal = 8.dp, vertical = 4.5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val num = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp, fontFeatureSettings = "tnum")
        Text("${r.rank}", color = r.zone?.let(::zoneColor) ?: ShashaColors.LeagueRank, modifier = Modifier.width(22.dp),
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Crest(r.team, 11.dp)
            Text(r.team.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false), style = body(8.sp, FontWeight.SemiBold))
            if (mine) Text(yours, color = ShashaColors.Gold, maxLines = 1,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 5.5.sp, letterSpacing = 0.08.em),
                modifier = Modifier.background(ShashaColors.LeagueYours, RoundedCornerShape(2.5.dp)).padding(horizontal = 3.dp, vertical = 1.dp))
        }
        listOf(r.played, r.won, r.drawn, r.lost).forEach { Text("$it", color = ShashaColors.LeagueRowText, modifier = Modifier.width(25.dp), style = num) }
        Text(gd, color = ShashaColors.LeagueRowText, modifier = Modifier.width(32.dp), style = num)
        Text("${r.points}", color = ShashaColors.TextPrimary, modifier = Modifier.width(32.dp), style = num.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold))
        Row(Modifier.width(75.dp), horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
            r.form.takeLast(5).forEach { c ->
                Box(Modifier.size(6.dp).background(when (c) { 'W' -> ShashaColors.LeagueWin; 'D' -> ShashaColors.LeagueDraw; else -> ShashaColors.LeagueLoss }, RoundedCornerShape(1.5.dp)))
            }
        }
    }
}

/** The plan doesn't have this season: say so, with the seasons it has. */
@Composable
private fun PlanBox(t: LeagueAnswer.NotInPlan, state: LeagueUiState) {
    val season = state.season?.let { Seasons.label(state.competitionId, it) } ?: ""
    val text = if (t.fromSeason != null && t.toSeason != null) stringResource(R.string.lg_table_not_in_plan, state.name, season, t.fromSeason!!, t.toSeason!!)
    else stringResource(R.string.lg_table_not_in_plan_plain, state.name, season)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(ShashaColors.LeagueFixture).border(0.5.dp, ShashaColors.LeagueFixtureLine, RoundedCornerShape(9.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.lg_not_in_plan_title), color = ShashaColors.TextPrimary, style = body(9.sp, FontWeight.Bold))
        Text(text, color = ShashaColors.TextSecondary, style = body(8.sp))
    }
}

/** Matchday games (or yesterday to tomorrow) and top scorers. */
@Composable
private fun Aside(
    state: LeagueUiState, vm: LeaguePageViewModel, time: (Long) -> String, modifier: Modifier, first: FocusRequester?,
    returnMod: (String) -> Modifier, onOpen: (GameItem) -> Unit,
) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val round = state.round
        val md = round?.let(FollowCatalog::matchday)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val kicker = when {
                state.recent || round == null -> stringResource(R.string.lg_recent_kicker)
                md != null -> stringResource(R.string.lg_matchday_kicker, md)
                else -> roundLabel(round).uppercase()
            }
            Text(kicker, color = ShashaColors.LeagueKicker, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() },
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.12.em))
            if (!state.recent && state.rounds.size > 1) {
                val prev = state.rounds.getOrNull(state.roundIndex - 1)?.let { FollowCatalog.matchday(it)?.toString() ?: roundLabel(it) }
                val next = state.rounds.getOrNull(state.roundIndex + 1)?.let { FollowCatalog.matchday(it)?.toString() ?: roundLabel(it) }
                Text(listOfNotNull(prev?.let { "◀ $it" }, next?.let { "$it ▶" }).joinToString(" · "), color = ShashaColors.WeekSub, maxLines = 1, style = body(7.sp))
            }
        }
        val shown = vm.shown(state)
        when {
            state.fixturesLoading && state.fixtures.isEmpty() -> Note(stringResource(R.string.lg_fixtures_loading))
            state.fixtures.isEmpty() -> Note(stringResource(if (state.recent) R.string.lg_no_recent else R.string.lg_no_fixtures))
            shown.isEmpty() -> Note(stringResource(R.string.lg_no_fixtures_mode, state.follow?.let { modeLabel(it) } ?: ""))
            else -> shown.forEachIndexed { i, item ->
                val focus = if (i == 0 && first != null) Modifier.focusRequester(first) else Modifier
                FixtureLine(item, state.recent, vm.mine(item.game, state), time, focus.then(returnMod("fx:" + item.game.id))) { onOpen(item) }
            }
        }
        Text(stringResource(R.string.lg_scorers), color = ShashaColors.LeagueKicker, modifier = Modifier.padding(top = 5.dp).semantics { heading() },
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.12.em))
        when (val s = state.scorers) {
            null -> Note(stringResource(R.string.lg_scorers_loading))
            is LeagueAnswer.NotInPlan -> Note(stringResource(R.string.lg_not_in_plan_short))
            LeagueAnswer.Unavailable -> Note(stringResource(R.string.lg_scorers_unavailable))
            is LeagueAnswer.Ok -> if (s.value.isEmpty()) Note(stringResource(R.string.lg_scorers_none)) else s.value.take(4).forEach { ScorerLine(it) }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun FixtureLine(item: GameItem, withDay: Boolean, mine: Boolean, time: (Long) -> String, modifier: Modifier, onClick: () -> Unit) {
    val g = item.game
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(6.dp)
    val gold = mine || EventImportance.isBig(g)
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val zone = ZoneId.systemDefault()
    val status = when (g.status) {
        GameStatus.LIVE -> listOfNotNull(stringResource(R.string.home_game_live), g.clock ?: g.minute?.let { "$it′" }).joinToString(" ")
        GameStatus.FINISHED -> stringResource(R.string.home_game_ft)
        GameStatus.SCHEDULED -> {
            val day = Instant.ofEpochMilli(g.kickoffMs).atZone(zone).toLocalDate()
            if (withDay || day != java.time.LocalDate.now(zone)) day.dayOfWeek.getDisplayName(DayStyle.SHORT, locale) + " " + time(g.kickoffMs) else time(g.kickoffMs)
        }
    }
    val title = if (g.status == GameStatus.SCHEDULED) "${g.home.name} ${stringResource(R.string.sp_row_vs)} ${g.away.name}"
    else "${g.home.name} ${g.homeScore ?: 0}–${g.awayScore ?: 0} ${g.away.name}"
    val channel = item.best?.channel?.name ?: stringResource(R.string.sr_no_channel)
    Row(
        modifier.fillMaxWidth().focusRing(interaction, 6.dp, scale = 1.03f).clip(shape)
            .background(if (gold) ShashaColors.LeagueMine else ShashaColors.LeagueFixture)
            .border(0.5.dp, if (gold) ShashaColors.LeagueBigLine else ShashaColors.LeagueFixtureLine, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$status, $title, $channel" }
            .padding(horizontal = 7.dp, vertical = 5.5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(status, color = if (g.status == GameStatus.LIVE) ShashaColors.FollowKicker else ShashaColors.TextPrimary, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.width(if (withDay || status.length > 6) 52.dp else 35.dp), style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp))
        Text(title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = body(7.5.sp, FontWeight.SemiBold))
        Text(channel, color = ShashaColors.WeekSub, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.width(62.dp), style = body(6.5.sp))
    }
}

@Composable
private fun ScorerLine(s: Scorer) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(ShashaColors.LeagueFixture).padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(s.name, color = ShashaColors.TextPrimary, maxLines = 1, style = body(7.5.sp))
        Text(" · " + s.team.name, color = ShashaColors.WeekSub, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = body(7.5.sp))
        Text("${s.goals}", color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp))
    }
}

private fun zoneColor(z: TableZone): Color = when (z) {
    TableZone.CHAMPIONS -> ShashaColors.Accent
    TableZone.EUROPA -> ShashaColors.LeagueEuropa
    TableZone.CONFERENCE -> ShashaColors.LeagueConference
    TableZone.PROMOTION -> ShashaColors.LeaguePromotion
    TableZone.RELEGATION -> ShashaColors.LeagueLoss
    TableZone.OTHER -> ShashaColors.LeagueRank
}

@Composable
private fun zoneLabel(z: TableZone) = stringResource(when (z) {
    TableZone.CHAMPIONS -> R.string.lg_zone_champions
    TableZone.EUROPA -> R.string.lg_zone_europa
    TableZone.CONFERENCE -> R.string.lg_zone_conference
    TableZone.PROMOTION -> R.string.lg_zone_promotion
    TableZone.RELEGATION -> R.string.lg_zone_relegation
    TableZone.OTHER -> R.string.lg_zone_other
})

@Composable
private fun Note(text: String) = Text(text, color = ShashaColors.TextSecondary, style = body(8.sp), modifier = Modifier.padding(vertical = 4.dp))

/**
 * A round the proxy names by its dates ("20261212-20261214") as "12–14 Dec" or "30 Nov – 2 Dec", in the app's
 * language; knockout names ("Quarter-finals") pass through.
 */
private fun roundLabel(round: String): String {
    val (a, b) = FollowCatalog.roundDates(round) ?: return round
    val locale = java.util.Locale.getDefault()
    val day = java.time.format.DateTimeFormatter.ofPattern("d", locale)
    val dayMonth = java.time.format.DateTimeFormatter.ofPattern("d MMM", locale)
    return when {
        a == b -> a.format(dayMonth)
        a.month == b.month -> "${a.format(day)}–${b.format(dayMonth)}"
        else -> "${a.format(dayMonth)} – ${b.format(dayMonth)}"
    }
}

private fun body(size: TextUnit, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = BodyFamily, fontWeight = weight, fontSize = size)
