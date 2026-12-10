package app.shasha.tv.ui.screens.sports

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.sports.EventImportance
import app.shasha.core.sports.EventMood
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.Follows
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.HeroReason
import app.shasha.core.sports.SportsTab
import app.shasha.core.sports.Team
import app.shasha.tv.R
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.ColorKey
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
import app.shasha.tv.ui.screens.vod.HomeChip
import app.shasha.tv.ui.screens.vod.MatchNightScene
import app.shasha.tv.ui.screens.vod.leagueAccent
import app.shasha.tv.ui.screens.vod.leagueName
import app.shasha.tv.ui.screens.vod.sportName
import app.shasha.tv.ui.screens.vod.tone
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

/*
 * 6.1 Sports (design canvas board Sports.dc.html, design px ÷ 2): title, tabs and day picker on one line; "Live
 * now for you" cards; the picked day's games by league on the left; Yours (followed teams) on the right. The
 * board's This week, Match day, Fight night, Tables and Highlights links wait for their screens (6.2, 6.14,
 * 6.7, 6.5, 6.13) and are left out until then.
 */

private val LIST_TOP = 226.dp
/** With nothing live the day list moves up under the "Nothing live" line instead of leaving the cards' space empty. */
private val LIST_TOP_NO_LIVE = 96.dp
private val LIST_W = 550.dp
private val ASIDE_W = 260.dp
private const val MAX_TILES = 6

@Composable
fun SportsScreen(
    vm: SportsViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onChannel: (String) -> Unit,
    onSearch: () -> Unit,
    /** Edit profile for this profile id (its My sports section holds the follows). */
    onEditProfile: (Long) -> Unit,
    /** Match day (6.14). */
    onMatchDay: () -> Unit = {},
    /** This week (6.2). */
    onWeek: () -> Unit = {},
    /** League page, for a football league's header in the day list. */
    onLeague: (String) -> Unit = {},
    /** Team page, for a tile under Yours. */
    onTeam: (Team) -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val onMySports: (() -> Unit)? = profile?.id?.let { id -> { onEditProfile(id) } }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val gameDetail by vm.gameDetail.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(settings?.clock ?: ClockFormat.AUTO)
    val clockTime = rememberTimeFormat(settings?.clock ?: ClockFormat.AUTO, withPeriod = true)
    val scope = rememberCoroutineScope()

    // Game panel (04-04), as on Home: Back returns focus to whatever opened it.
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
    fun watch(item: GameItem, key: String) {
        val best = item.best
        if (best == null) open(item, key) else { vm.watchGame(item, best); onChannel(best.channel.key) }
    }
    fun returnMod(key: String) = if (key == returnKey) Modifier.focusRequester(returnFocus) else Modifier

    val searchLabel = stringResource(R.string.hint_search)
    val mySports = stringResource(R.string.sp_my_sports)
    RemoteActions(
        options = listOfNotNull(
            onMySports?.let { RemoteOption(mySports, onSelect = it) },
            RemoteOption(searchLabel, colorKey = ColorKey.Yellow, onSelect = onSearch),
        ),
        onAction = { a -> if (a == RemoteAction.Search) { onSearch(); true } else false },
    )

    MenuShell(
        // The match panel sits over the rail and hint bar, so its scrim quiets the whole screen.
        overlay = {
            panelGame?.let { g ->
                GamePanel(g, time(g.game.kickoffMs), vm.pausedUntil(g.game.sport)?.let(clockTime),
                    onWatch = { c -> panelGameId = null; vm.watchGame(g, c); onChannel(c.channel.key) }, onAllSports = null,
                    onClose = {
                        panelGameId = null
                        scope.launch { kotlinx.coroutines.delay(32); runCatching { returnFocus.requestFocus() } }
                    })
            }
        },
        active = RailDest.Sports,
        backdrop = PlaceholderArt.backdropFor("sports"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.hint_open)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Mic, searchLabel),
            Hint(HintKey.Pill(stringResource(R.string.key_hold_ok)), stringResource(R.string.hint_options)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        contentStart = 76.dp,
        background = {
            Box(Modifier.fillMaxSize().background(ShashaColors.Bg))
            MatchNightScene(EventMood.NIGHT, Modifier.fillMaxSize())
        },
    ) {
        Box(Modifier.fillMaxSize().onFocusChanged { contentFocused = it.hasFocus }) {
            Header(state, firstFocus.takeIf { state.live.isEmpty() && state.groups.isEmpty() && state.fields.isEmpty() }, vm::selectTab, vm::selectDay, settings?.matchDayAutoSwitch == true, onMatchDay, onWeek)
            if (state.kids) {
                Text(stringResource(R.string.sp_kids), color = ShashaColors.TextSecondary, style = body(9.sp), modifier = Modifier.padding(top = 70.dp))
                return@Box
            }
            LiveNow(state, time, firstFocus.takeIf { state.live.isNotEmpty() }, ::returnMod) { watch(it, "live:" + it.game.id) }
            Row(Modifier.padding(top = if (state.live.isEmpty()) LIST_TOP_NO_LIVE else LIST_TOP, end = 48.dp).fillMaxSize(), horizontalArrangement = Arrangement.SpaceBetween) {
                DayList(state, time, firstFocus.takeIf { state.live.isEmpty() }, ::returnMod, { id -> returnKey = "league:$id"; onLeague(id) }) { open(it, "row:" + it.game.id) }
                Yours(state, time, ::returnMod, onMySports, onTeam = { t -> returnKey = "teamtile:" + t.id; onTeam(t) }) { open(it, "team:" + it.game.id) }
            }
        }
    }
    // First focus: the first live card (drawn with the ring on the board), else the first game, else the tabs.
    LaunchedEffect(state.loading) {
        if (state.loading || contentFocused) return@LaunchedEffect
        kotlinx.coroutines.delay(48)
        // Back from the League page: its header again, when it's still on the list.
        if ((returnKey?.startsWith("league:") == true || returnKey?.startsWith("teamtile:") == true) && runCatching { returnFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        runCatching { firstFocus.requestFocus() }
    }
}

@Composable
private fun Header(state: SportsUiState, tabFocus: FocusRequester?, onTab: (SportsTab) -> Unit, onDay: (Int) -> Unit, matchDayOn: Boolean, onMatchDay: () -> Unit, onWeek: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, end = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(RailDest.Sports.label), color = ShashaColors.TextPrimary, modifier = Modifier.semantics { heading() },
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.02).em))
        if (!state.kids) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            state.tabs.forEachIndexed { i, t ->
                HomeChip(tabLabel(t), t == state.tab, { onTab(t) }, if (i == 0 && tabFocus != null) Modifier.focusRequester(tabFocus) else Modifier)
            }
        }
        Spacer(Modifier.weight(1f))
        if (!state.kids) HomeChip(stringResource(R.string.wk_pill), false, onWeek)
        if (!state.kids) HomeChip(stringResource(if (matchDayOn) R.string.md_pill_on else R.string.md_pill_off), false, onMatchDay, live = matchDayOn)
        if (!state.kids) Row(
            Modifier.clip(RoundedCornerShape(999.dp)).background(ShashaColors.SportsPill).border(0.5.dp, ShashaColors.White12, RoundedCornerShape(999.dp)).padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SportsViewModel.DAYS.forEach { d -> DayChip(dayLabel(state, d), d == state.day) { onDay(d) } }
        }
    }
}

@Composable
private fun tabLabel(t: SportsTab): String = when (t) {
    SportsTab.ForYou -> stringResource(R.string.sp_for_you)
    is SportsTab.Of -> stringResource(sportName(t.sport))
}

@Composable
private fun DayChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Text(
        text, maxLines = 1, color = if (selected) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp),
        modifier = Modifier.focusRing(interaction, 999.dp, scale = 1.05f).clip(RoundedCornerShape(999.dp))
            .background(if (selected) ShashaColors.ButtonPrimaryBg else Color.Transparent)
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 7.dp, vertical = 4.dp),
    )
}

/** "Yesterday", "Today", "Tomorrow", then "Sat 13". */
@Composable
private fun dayLabel(state: SportsUiState, offset: Int): String = when (offset) {
    -1 -> stringResource(R.string.sp_yesterday)
    0 -> stringResource(R.string.sp_today)
    1 -> stringResource(R.string.sp_tomorrow)
    else -> state.today.plusDays(offset.toLong()).format(DateTimeFormatter.ofPattern("EEE d", LocalConfiguration.current.locales[0]))
}

@Composable
private fun LiveNow(state: SportsUiState, time: (Long) -> String, first: FocusRequester?, returnMod: (String) -> Modifier, onClick: (GameItem) -> Unit) {
    val forYou = state.tab == SportsTab.ForYou
    Column(Modifier.fillMaxWidth().padding(top = 65.dp, end = 48.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(5.dp).background(ShashaColors.FollowKicker, CircleShape))
                Text(stringResource(if (state.live.isEmpty()) R.string.sp_live_none else if (forYou) R.string.sp_live_title else R.string.sp_live_title_sport),
                    color = ShashaColors.TextPrimary, modifier = Modifier.semantics { heading() }, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp))
            }
            Text(stringResource(if (state.live.isEmpty()) R.string.sp_live_none_note else if (forYou) R.string.sp_live_note else R.string.sp_live_note_sport),
                color = ShashaColors.SportsNote, style = body(7.5.sp))
        }
        if (state.live.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            state.live.forEachIndexed { i, item ->
                val key = "live:" + item.game.id
                LiveCard(item, state.follows, time, Modifier.weight(1f).then(if (i == 0 && first != null) Modifier.focusRequester(first) else Modifier).then(returnMod(key))) { onClick(item) }
            }
            // Keep three columns: one or two cards stay card-sized.
            repeat(3 - state.live.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** A live card: league and clock, both teams with their scores, the channel and why it's yours. */
@Composable
private fun LiveCard(item: GameItem, follows: Follows, time: (Long) -> String, modifier: Modifier, onClick: () -> Unit) {
    val g = item.game
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)
    val accent = leagueAccent(g)
    val league = leagueName(g.competitionId, g)
    val clock = listOfNotNull(stringResource(R.string.home_game_live), g.clock ?: g.minute?.let { "$it′" }).joinToString(" ")
    val channel = channelLine(item)
    val why = whyLabel(g, follows)
    val desc = stringResource(R.string.home_score_desc, g.home.name, g.homeScore?.toString() ?: "", g.away.name, g.awayScore?.toString() ?: "")
    Column(
        modifier.focusRing(interaction, 10.dp, scale = 1.04f).clip(shape).background(ShashaColors.SportsLiveCard).border(0.5.dp, ShashaColors.White12, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(desc, league, clock, channel, why).joinToString(", ") }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(league.uppercase(), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.08.em))
            Text(clock, color = ShashaColors.Bg, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp),
                modifier = Modifier.padding(start = 4.dp).background(ShashaColors.FollowKicker, RoundedCornerShape(3.dp)).padding(horizontal = 4.5.dp, vertical = 1.5.dp))
        }
        LiveSide(g.home, g.homeScore)
        LiveSide(g.away, g.awayScore)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(channel, color = ShashaColors.SportsChannel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = body(7.sp))
            if (why != null) Text(why, color = ShashaColors.SportsChannel, maxLines = 1, style = body(7.sp))
        }
    }
}

@Composable
private fun LiveSide(team: Team, score: Int?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Crest(team, 17.dp)
        Text(team.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp))
        Text(score?.toString() ?: "", color = ShashaColors.TextPrimary, textAlign = TextAlign.End, maxLines = 1,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, fontFeatureSettings = "tnum"))
    }
}

/** "Sport 3 HD · +2 more", or that no channel was found. */
@Composable
private fun channelLine(item: GameItem): String {
    val best = item.best ?: return stringResource(R.string.sr_no_channel)
    val more = item.channels.size - 1
    return if (more > 0) best.channel.name + " · " + pluralStringResource(R.plurals.sp_more_channels, more, more) else best.channel.name
}

@Composable
private fun whyLabel(g: Game, f: Follows): String? = when (EventImportance.reason(g, f)) {
    HeroReason.BothTeams, is HeroReason.YourTeam -> stringResource(R.string.sp_why_team)
    is HeroReason.League -> stringResource(R.string.sp_why_league)
    HeroReason.BigGame -> stringResource(R.string.sp_why_big)
    HeroReason.Clash, null -> null
}

@Composable
private fun DayList(state: SportsUiState, time: (Long) -> String, first: FocusRequester?, returnMod: (String) -> Modifier, onLeague: (String) -> Unit, onClick: (GameItem) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val date = state.today.plusDays(state.day.toLong())
    val full = date.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
    val title = if (state.day in -1..1) stringResource(R.string.sp_list_title, dayLabel(state, state.day), full) else full
    Column(Modifier.width(LIST_W).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = ShashaColors.TextPrimary, modifier = Modifier.semantics { heading() }, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp))
            Text(stringResource(if (state.tab == SportsTab.ForYou && !state.follows.isEmpty) R.string.sp_list_note else R.string.sp_list_note_sport), color = ShashaColors.SportsNote, style = body(7.5.sp))
        }
        val empty = when {
            state.loading || state.dayLoading -> R.string.sp_list_loading
            state.groups.isNotEmpty() || state.fields.isNotEmpty() -> null
            state.tab == SportsTab.ForYou && !state.follows.isEmpty -> R.string.sp_list_empty_follow
            state.tabs.size == 1 -> R.string.sp_no_games
            else -> R.string.sp_list_empty
        }
        if (empty != null) {
            Text(stringResource(empty), color = ShashaColors.TextSecondary, style = body(8.5.sp), modifier = Modifier.padding(top = 4.dp))
            return@Column
        }
        val list = rememberLazyListState()
        LaunchedEffect(state.tab, state.day) { list.scrollToItem(0) }
        // Leaderboards with your driver or golfer come before the games; the others after them.
        val (mineFields, otherFields) = state.fields.partition { e -> e.entries.any { it.id in state.follows.teams } }
        val firstField = (mineFields.firstOrNull() ?: otherFields.firstOrNull().takeIf { state.groups.isEmpty() })?.id
        val firstId = if (firstField != null) null else state.groups.firstOrNull()?.games?.firstOrNull()?.game?.id
        fun androidx.compose.foundation.lazy.LazyListScope.fields(list: List<app.shasha.core.sports.FieldEvent>) = list.forEach { e ->
            item(key = "fh:" + e.id) { FieldHeader(e) }
            item(key = "f:" + e.id) {
                FieldCard(e, state.follows, time, Modifier.then(if (e.id == firstField && first != null) Modifier.focusRequester(first) else Modifier).then(returnMod("field:" + e.id)))
            }
        }
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
            fields(mineFields)
            state.groups.forEach { gu ->
                item(key = "h:" + (gu.group.competitionId ?: gu.group.competition)) { GroupHeader(gu, returnMod, onLeague) }
                items(gu.games, key = { "r:" + it.game.id }) { item ->
                    val key = "row:" + item.game.id
                    GameRow(item, state.follows, time, Modifier.then(if (item.game.id == firstId && first != null) Modifier.focusRequester(first) else Modifier).then(returnMod(key))) { onClick(item) }
                }
            }
            fields(otherFields)
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

/** "LA LIGA  Matchday 17 ›" in the league's colour; a football league's header opens its League page. */
@Composable
private fun GroupHeader(gu: GroupUi, returnMod: (String) -> Modifier, onLeague: (String) -> Unit) {
    val g = gu.games.firstOrNull()?.game
    val accent = g?.let { leagueAccent(it) } ?: ShashaColors.Accent
    val round = gu.group.round?.let { r -> FollowCatalog.matchday(r)?.let { stringResource(R.string.mn_matchday, it) } ?: r }
    val id = gu.group.competitionId?.takeIf { g?.sport == app.shasha.core.sports.SportKind.FOOTBALL }
    val interaction = remember { MutableInteractionSource() }
    val name = leagueName(gu.group.competitionId, g)
    val openLabel = stringResource(R.string.lg_open, name)
    val link = if (id == null) Modifier.semantics(mergeDescendants = true) { heading() }
    // Full width, so ▲▼ stop on it between the games like on a row.
    else returnMod("league:$id").fillMaxWidth().focusRing(interaction, 4.dp, scale = 1.01f).clip(RoundedCornerShape(4.dp))
        .clickable(interaction, indication = null, role = Role.Button) { onLeague(id) }
        .semantics(mergeDescendants = true) { heading(); contentDescription = openLabel }.padding(horizontal = 3.dp, vertical = 2.dp)
    Row(Modifier.padding(top = 5.dp, bottom = 1.dp).then(link), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(2.dp, 7.dp).background(accent, RoundedCornerShape(1.dp)))
        Text(leagueName(gu.group.competitionId, g).uppercase(), color = accent, maxLines = 1,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.1.em))
        if (round != null) Text(round, color = ShashaColors.SportsVs, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 6.5.sp))
        if (id != null) Text("›", color = accent, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.sp))
    }
}

/** A game on the day list: time or clock, the two teams, score, channel and what OK does. */
@Composable
private fun GameRow(item: GameItem, follows: Follows, time: (Long) -> String, modifier: Modifier, onClick: () -> Unit) {
    val g = item.game
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(6.dp)
    val mine = EventImportance.mine(g, follows)
    val status = when (g.status) {
        GameStatus.LIVE -> g.clock ?: g.minute?.let { "$it′" } ?: stringResource(R.string.home_game_live)
        GameStatus.FINISHED -> stringResource(R.string.home_game_ft)
        GameStatus.SCHEDULED -> time(g.kickoffMs)
    }
    val score = if (g.homeScore != null && g.awayScore != null) "${g.homeScore}–${g.awayScore}" else "–"
    val channel = channelLine(item)
    val action = stringResource(if (g.status == GameStatus.LIVE && item.best != null) R.string.sp_act_watch else R.string.sp_act_details)
    val desc = stringResource(R.string.home_score_desc, g.home.name, g.homeScore?.toString() ?: "", g.away.name, g.awayScore?.toString() ?: "")
    Row(
        modifier.fillMaxWidth().focusRing(interaction, 6.dp, scale = 1.02f).clip(shape).background(ShashaColors.SportsRow)
            .border(0.5.dp, if (mine) ShashaColors.SportsRowMine else ShashaColors.SportsRowLine, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOf(status, desc, channel).joinToString(", ") }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text(status, maxLines = 1, modifier = Modifier.width(40.dp),
            color = when (g.status) { GameStatus.LIVE -> ShashaColors.FollowKicker; GameStatus.FINISHED -> ShashaColors.SportsNote; GameStatus.SCHEDULED -> ShashaColors.TextPrimary },
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp, fontFeatureSettings = "tnum"))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            TeamDot(g.home)
            Text(g.home.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false), style = body(8.5.sp, FontWeight.SemiBold))
            Text(stringResource(R.string.sp_row_vs), color = ShashaColors.SportsVs, maxLines = 1, style = body(8.5.sp))
            TeamDot(g.away)
            Text(g.away.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false), style = body(8.5.sp, FontWeight.SemiBold))
            if (mine) Text(stringResource(R.string.sp_your_team), color = ShashaColors.Gold, maxLines = 1,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 5.5.sp, letterSpacing = 0.08.em),
                modifier = Modifier.background(ShashaColors.GoldSoft, RoundedCornerShape(2.5.dp)).padding(horizontal = 3.5.dp, vertical = 1.5.dp))
        }
        Text(score, color = ShashaColors.TextPrimary, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(32.dp),
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, fontFeatureSettings = "tnum"))
        Text(channel, color = ShashaColors.SportsChannel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(96.dp), style = body(7.sp))
        Text(action, color = ShashaColors.TextPrimary, textAlign = TextAlign.Center, maxLines = 1, style = body(7.sp, FontWeight.SemiBold),
            modifier = Modifier.width(56.dp).background(ShashaColors.White10, RoundedCornerShape(999.dp)).padding(vertical = 3.5.dp))
    }
}

/** The team's colour as a dot with a light ring (the board draws both club colours). */
@Composable
private fun TeamDot(team: Team) {
    Box(Modifier.size(9.dp).background(team.tone(), CircleShape).border(1.dp, ShashaColors.White12, CircleShape))
}

/** Yours: the followed teams, two to a row, each with its live, next or last game. */
@Composable
private fun Yours(state: SportsUiState, time: (Long) -> String, returnMod: (String) -> Modifier, onMySports: (() -> Unit)?, onTeam: (Team) -> Unit, onClick: (GameItem) -> Unit) {
    Column(Modifier.width(ASIDE_W), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(stringResource(R.string.sp_yours), color = ShashaColors.TextPrimary, modifier = Modifier.semantics { heading() }, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp))
        if (state.teams.isEmpty()) {
            Text(stringResource(R.string.sp_yours_empty), color = ShashaColors.TextSecondary, style = body(8.sp))
            if (onMySports != null) HomeChip(stringResource(R.string.sp_my_sports), false, onMySports)
            return@Column
        }
        state.teams.take(MAX_TILES).chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // OK opens the Team page (the board's link); Hold OK › Open game opens its game panel.
                pair.forEach { t ->
                    TeamTileCard(t, state, time, Modifier.weight(1f).then(returnMod("teamtile:" + t.team.id)).then(t.game?.let { returnMod("team:" + it.game.id) } ?: Modifier),
                        onGame = t.game?.let { g -> { onClick(g) } }) { onTeam(t.team) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TeamTileCard(t: TeamTile, state: SportsUiState, time: (Long) -> String, modifier: Modifier, onGame: (() -> Unit)?, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(7.dp)
    val g = t.game?.game
    val line = g?.let { teamLine(t.team, it, state, time) } ?: stringResource(R.string.sp_team_none)
    val live = g?.status == GameStatus.LIVE
    val openGame = stringResource(R.string.tm_open_game)
    Row(
        modifier.remoteOptions(listOfNotNull(onGame?.let { RemoteOption(openGame, onSelect = it) }))
            .focusRing(interaction, 7.dp, scale = 1.04f).clip(shape).background(ShashaColors.SportsRow).border(0.5.dp, ShashaColors.White10, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 7.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (t.photo != null) app.shasha.tv.ui.screens.team.Headshot(t.photo, 17.dp, round = true) else Crest(t.team, 17.dp)
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(t.team.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp, FontWeight.Bold))
            Text(line, color = if (live) ShashaColors.FollowKicker else ShashaColors.SportsNote, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(6.5.sp))
        }
    }
}

/** "LIVE 71′ · 1–0 vs Al Hilal", "Today 21:00 · vs Barcelona", "Tomorrow 18:30 · at Sevilla", "FT 2–1 · vs Girona". */
@Composable
private fun teamLine(team: Team, g: Game, state: SportsUiState, time: (Long) -> String): String {
    val home = g.home.id == team.id
    val other = if (home) g.away.name else g.home.name
    val opp = stringResource(if (home) R.string.sp_vs else R.string.sp_at, other)
    val score = if (g.homeScore != null && g.awayScore != null) (if (home) "${g.homeScore}–${g.awayScore}" else "${g.awayScore}–${g.homeScore}") else ""
    return when (g.status) {
        GameStatus.LIVE -> stringResource(R.string.sp_team_live, listOfNotNull(stringResource(R.string.home_game_live), g.clock ?: g.minute?.let { "$it′" }).joinToString(" "), score, opp)
        GameStatus.FINISHED -> stringResource(R.string.sp_team_ft, score, opp)
        GameStatus.SCHEDULED -> {
            val zone = java.time.ZoneId.systemDefault()
            val day = java.time.Instant.ofEpochMilli(g.kickoffMs).atZone(zone).toLocalDate()
            stringResource(if (day == state.today) R.string.sp_team_today else R.string.sp_team_tomorrow, time(g.kickoffMs), opp)
        }
    }
}

private fun body(size: androidx.compose.ui.unit.TextUnit, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = BodyFamily, fontWeight = weight, fontSize = size)
