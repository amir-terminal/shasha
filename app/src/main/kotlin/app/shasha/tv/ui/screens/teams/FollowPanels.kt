package app.shasha.tv.ui.screens.teams

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.horizontalScroll

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.CompetitionChoice
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.FollowMode
import app.shasha.core.sports.FollowTab
import app.shasha.core.sports.SportKind
import app.shasha.core.sports.TeamChoice
import app.shasha.core.sports.asTeam
import app.shasha.tv.R
import app.shasha.tv.ui.components.LocalRemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.onboarding.SelectCard
import app.shasha.tv.ui.screens.onboarding.TvTextField
import app.shasha.tv.ui.screens.vod.Crest
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.screens.onboarding.collectStateFlowValue

fun FollowTab.color(): Color = when (this) {
    FollowTab.FOOTBALL -> ShashaColors.SportFootball
    FollowTab.MMA -> ShashaColors.SportMma
    FollowTab.BASKETBALL -> ShashaColors.SportBasketball
    FollowTab.TENNIS -> ShashaColors.SportTennis
    FollowTab.MOTORSPORT -> ShashaColors.SportMotorsport
    FollowTab.GOLF -> ShashaColors.SportGolf
    FollowTab.EVENTS -> ShashaColors.SportEvents
}

private fun FollowTab.label() = when (this) {
    FollowTab.FOOTBALL -> R.string.follow_tab_football
    FollowTab.MMA -> R.string.follow_tab_mma
    FollowTab.BASKETBALL -> R.string.follow_tab_basketball
    FollowTab.TENNIS -> R.string.follow_tab_tennis
    FollowTab.MOTORSPORT -> R.string.follow_tab_motorsport
    FollowTab.GOLF -> R.string.follow_tab_golf
    FollowTab.EVENTS -> R.string.follow_tab_events
}

private fun FollowMode.label() = when (this) {
    FollowMode.ALL -> R.string.follow_mode_all
    FollowMode.BIG_ONLY -> R.string.follow_mode_big
    FollowMode.MY_TEAMS -> R.string.follow_mode_mine
}

/** One line of the follow list: a group heading, up to four tiles, or a status line. */
private sealed interface FollowLine {
    val key: String

    data class Heading(override val key: String, val title: Int, val note: Int?) : FollowLine
    data class Tiles(override val key: String, val tiles: List<Any>) : FollowLine
    data class Status(override val key: String, val text: Int) : FollowLine
}

/**
 * The left half of 1.6: search, sport tabs with counts, and the groups of follow tiles (virtualized; the
 * design shows two rows a group, the rest scrolls). Hold OK on a tile sets its mode and alerts.
 */
@Composable
fun FollowList(picker: FollowPicker, firstTile: FocusRequester, modifier: Modifier = Modifier) {
    val s by picker.state.collectStateFlowValue()
    val t by picker.teams.state.collectStateFlowValue()
    val searching = s.competitionResults != null || t.results != null || t.searching

    val lines = remember(s, t, searching) {
        val out = ArrayList<FollowLine>()
        fun tiles(prefix: String, list: List<Any>) = list.chunked(4).forEachIndexed { i, row -> out += FollowLine.Tiles("$prefix$i", row) }
        if (searching) {
            val found = s.competitionResults.orEmpty()
            if (found.isNotEmpty()) { out += FollowLine.Heading("hc", R.string.follow_found, null); tiles("c", found) }
            out += FollowLine.Heading("ht", R.string.follow_teams_people, null)
            val status = teamStatus(t)
            if (status != null) out += FollowLine.Status("st", status)
            if (!t.searching) tiles("t", t.results.orEmpty())
        } else when (s.tab) {
            // Fighters and tennis players: no popular list, they're found by name in the search above.
            FollowTab.MMA, FollowTab.TENNIS, FollowTab.MOTORSPORT, FollowTab.GOLF -> {
                // Heading, its note and the empty line for the people of each sport.
                val (title, note, none) = when (s.tab) {
                    FollowTab.MMA -> Triple(R.string.follow_fighters, R.string.follow_fighters_d, R.string.follow_fighters_none)
                    FollowTab.MOTORSPORT -> Triple(R.string.follow_drivers, R.string.follow_drivers_d, R.string.follow_drivers_none)
                    FollowTab.GOLF -> Triple(R.string.follow_golfers, R.string.follow_golfers_d, R.string.follow_golfers_none)
                    else -> Triple(R.string.follow_players, R.string.follow_players_d, R.string.follow_players_none)
                }
                out += FollowLine.Heading("hl", R.string.follow_leagues, R.string.follow_leagues_d)
                tiles("l", picker.leagues(s.tab))
                out += FollowLine.Heading("hp", title, note)
                val people = t.picked.filter { FollowCatalog.tabOf(it.sport) == s.tab }
                if (people.isEmpty()) out += FollowLine.Status("pn", none)
                tiles("p", people)
            }
            FollowTab.EVENTS -> { out += FollowLine.Heading("he", R.string.follow_events, R.string.follow_events_d); tiles("e", picker.leagues(FollowTab.EVENTS)) }
            else -> {
                out += FollowLine.Heading("hl", R.string.follow_leagues, R.string.follow_leagues_d)
                tiles("l", picker.leagues(s.tab))
                out += FollowLine.Heading("ht", R.string.follow_teams, R.string.follow_teams_d)
                val teams = t.shown.filter { FollowCatalog.tabOf(it.sport) == s.tab }
                when {
                    t.popularLoading && teams.isEmpty() -> out += FollowLine.Status("tl", R.string.teams_loading)
                    teams.isEmpty() -> out += FollowLine.Status("tn", R.string.teams_popular_none)
                }
                tiles("t", teams.take(12))
            }
        }
        out
    }
    val firstTilesKey = lines.firstOrNull { it is FollowLine.Tiles }?.key
    // The options menu takes focus; when it closes, focus goes back to the tile it was opened on.
    val tileFocus = remember { HashMap<String, FocusRequester>() }
    var lastTile by remember { mutableStateOf<String?>(null) }
    val host = LocalRemoteActions.current
    val menuOpen = host.menu != null
    LaunchedEffect(menuOpen) {
        if (!menuOpen) lastTile?.let { id -> kotlinx.coroutines.delay(32); runCatching { tileFocus[id]?.requestFocus() } }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TvTextField(
            t.query, { q -> picker.setQuery(q.take(30)) }, "",
            placeholder = stringResource(R.string.follow_search), keyboardType = KeyboardType.Text, gap = 0.dp, fieldPadding = 9.dp,
        )
        // Seven sports don't fit the half screen: the row scrolls as focus moves along it.
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            FollowTab.entries.forEach { tab -> TabChip(tab, tab == s.tab && !searching, picker.count(tab)) { picker.setTab(tab) } }
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp, start = 3.dp, end = 3.dp),
        ) {
            items(lines, key = { it.key }) { line ->
                when (line) {
                    is FollowLine.Heading -> Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(line.title).uppercase(), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = .14.em))
                        line.note?.let { Text(stringResource(it), color = ShashaColors.FollowGroupNote, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp)) }
                    }
                    is FollowLine.Status -> Text(stringResource(line.text), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp, lineHeight = 12.sp))
                    is FollowLine.Tiles -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        line.tiles.forEachIndexed { i, item ->
                            val id = when (item) { is CompetitionChoice -> item.id; is TeamChoice -> item.id; else -> "" }
                            val requester = remember(id) { FocusRequester() }.also { tileFocus[id] = it }
                            val m = Modifier.weight(1f)
                                .let { if (line.key == firstTilesKey && i == 0) it.focusRequester(firstTile) else it }
                                .focusRequester(requester)
                                .onFocusChanged { f -> if (f.hasFocus) lastTile = id }
                            when (item) {
                                is CompetitionChoice -> CompetitionTile(item, s.follow(item.id), picker, m)
                                is TeamChoice -> TeamTile(item, item.id in t.pickedIds, item.id !in s.mutedTeams, picker, m)
                            }
                        }
                        repeat(4 - line.tiles.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private fun teamStatus(t: TeamPickerState): Int? = when {
    t.searching -> R.string.teams_searching
    t.problem == TeamProblem.BUSY -> R.string.teams_busy
    t.problem == TeamProblem.FAILED -> R.string.teams_failed
    t.query.isNotBlank() && t.query.trim().length < 3 -> R.string.teams_short
    t.results?.isEmpty() == true -> R.string.follow_none
    else -> null
}

@Composable
private fun TabChip(tab: FollowTab, on: Boolean, count: Int, onSelect: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val selected = stringResource(R.string.a11y_selected)
    Row(
        Modifier
            .onFocusChanged { if (it.isFocused) onSelect() }
            .focusRing(interaction, 12.dp)
            .background(if (on) ShashaColors.ButtonPrimaryBg else ShashaColors.White10, RoundedCornerShape(12.dp))
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onSelect)
            .semantics(mergeDescendants = true) { if (on) stateDescription = selected }
            .padding(horizontal = 9.dp, vertical = 5.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(stringResource(tab.label()), color = if (on) ShashaColors.Bg else ShashaColors.TextBody, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
        if (count > 0) {
            Text(
                count.toString(), color = ShashaColors.Bg,
                modifier = Modifier.background(tab.color(), RoundedCornerShape(50)).padding(horizontal = 4.dp, vertical = 1.dp),
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp),
            )
        }
    }
}

@Composable
private fun CompetitionTile(c: CompetitionChoice, follow: CompetitionFollow?, picker: FollowPicker, modifier: Modifier) {
    val on = follow != null
    val modes = FollowMode.entries.map { m ->
        val mark = if (follow?.mode == m) "✓ " else ""
        RemoteOption(mark + stringResource(m.label())) { picker.setMode(c, m) }
    }
    val alerts = if (follow != null) {
        listOf(RemoteOption(stringResource(if (follow.alerts) R.string.follow_alerts_on else R.string.follow_alerts_off)) { picker.setAlerts(c, !follow.alerts) })
    } else emptyList()
    val toggle = RemoteOption(stringResource(if (on) R.string.follow_unfollow else R.string.follow_follow)) { picker.toggle(c) }
    Tile(
        on, c.tab.color(), { picker.toggle(c) }, modifier.remoteOptions(modes + alerts + toggle),
        name = c.name, sub = follow?.let { stringResource(it.mode.label()) } ?: c.detail,
    ) {
        Box(Modifier.size(20.dp).background(Color(c.color), RoundedCornerShape(5.5.dp)), contentAlignment = Alignment.Center) {
            Text(c.short, color = Color(c.ink), maxLines = 1, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp))
        }
    }
}

@Composable
private fun TeamTile(t: TeamChoice, on: Boolean, alerts: Boolean, picker: FollowPicker, modifier: Modifier) {
    val team = remember(t) { t.asTeam() }
    val options = buildList {
        if (on) add(RemoteOption(stringResource(if (alerts) R.string.follow_alerts_on else R.string.follow_alerts_off)) { picker.setTeamAlerts(t, !alerts) })
        add(RemoteOption(stringResource(if (on) R.string.follow_unfollow else R.string.follow_follow)) { picker.toggleTeam(t) })
    }
    Tile(on, FollowCatalog.tabOf(t.sport).color(), { picker.toggleTeam(t) }, modifier.remoteOptions(options), name = t.name, sub = t.detail) {
        Crest(team, 18.dp)
    }
}

@Composable
private fun Tile(
    on: Boolean,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier,
    name: String,
    sub: String?,
    icon: @Composable () -> Unit,
) {
    SelectCard(
        on, onClick, modifier, radius = 7.dp, role = Role.Checkbox,
        selectedBg = color.copy(alpha = .12f), idleBg = ShashaColors.FollowTile, ringColor = color, showSelectionRing = false,
        description = listOfNotNull(name, sub).joinToString(", "),
    ) {
        // Followed = a thin outline inside the tile (1.6), so it never reads as the focus ring.
        if (on) Box(Modifier.matchParentSize().border(1.dp, color, RoundedCornerShape(7.dp)))
        Row(Modifier.padding(horizontal = 7.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            icon()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
                sub?.let { Text(it, color = if (on) color else ShashaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp)) }
            }
            if (on) {
                Box(Modifier.size(12.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_check), null, Modifier.size(7.dp), colorFilter = ColorFilter.tint(ShashaColors.Bg))
                }
            }
        }
    }
}

private data class MixChip(val name: String, val color: Color)
private data class PreviewRow(val title: String, val sub: String, val badge: String, val color: Color)

/** The right panel of 1.6: what's followed and how Home will look with it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FollowSummary(picker: FollowPicker, modifier: Modifier = Modifier) {
    val s by picker.state.collectStateFlowValue()
    val t by picker.teams.state.collectStateFlowValue()
    val chips = FollowTab.entries.flatMap { tab ->
        s.competitions.filter { it.choice.tab == tab }.map { MixChip(it.choice.name, tab.color()) } +
            t.picked.filter { FollowCatalog.tabOf(it.sport) == tab }.map { MixChip(it.name, tab.color()) }
    }
    val sports = FollowCatalog.sports(t.picked.map { it.sport }, s.competitions.filter { it.choice.tab != FollowTab.EVENTS }.map { it.choice.id })
    val main = stringResource(R.string.follow_badge_main)
    val whenOn = stringResource(R.string.follow_badge_when)
    val rows = buildList {
        sports.forEachIndexed { i, sport ->
            val tab = FollowCatalog.tabOf(sport)
            val title = stringResource(tab.label())
            add(
                if (i == 0) PreviewRow(title, stringResource(R.string.follow_row_main_s), main, tab.color())
                else PreviewRow(title, stringResource(if (sport == SportKind.FIGHT) R.string.follow_row_mma_s else R.string.follow_row_teams_s), whenOn, tab.color()),
            )
        }
        if (s.competitions.any { it.choice.tab == FollowTab.EVENTS }) {
            add(PreviewRow(stringResource(R.string.follow_row_events), stringResource(R.string.follow_row_events_s), stringResource(R.string.follow_badge_event), ShashaColors.SportEvents))
        }
        add(PreviewRow(stringResource(R.string.follow_row_continue), stringResource(R.string.follow_row_continue_s), "", ShashaColors.TextMuted))
    }.let { if (it.size > 4) it.take(3) + it.last() else it }

    Column(
        modifier.background(ShashaColors.FollowPanel, RoundedCornerShape(13.dp)).border(0.5.dp, ShashaColors.White10, RoundedCornerShape(13.dp))
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.follow_mix).uppercase(), color = ShashaColors.Accent, modifier = Modifier.weight(1f), style = Kicker)
            Text(pluralStringResource(R.plurals.follow_count, chips.size, chips.size), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        }
        if (chips.isEmpty()) {
            Text(stringResource(R.string.follow_mix_none), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), maxLines = 4) {
                chips.forEach { c ->
                    Row(
                        Modifier.background(ShashaColors.White7, RoundedCornerShape(50)).padding(start = 4.dp, end = 6.dp, top = 3.5.dp, bottom = 3.5.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(Modifier.size(6.dp).background(c.color, CircleShape))
                        Text(c.name, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp))
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(ShashaColors.White7))
        Text(stringResource(R.string.follow_preview).uppercase(), color = ShashaColors.TextMuted, style = Kicker)
        Column(
            Modifier.fillMaxWidth().height(48.dp)
                .background(Brush.linearGradient(0f to ShashaColors.FollowHeroA, .55f to ShashaColors.FollowHeroB, 1f to ShashaColors.FollowHeroC), RoundedCornerShape(7.dp))
                .padding(horizontal = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Text(stringResource(R.string.follow_hero_k).uppercase(), color = ShashaColors.Gold, style = Kicker.copy(fontSize = 6.sp))
            Text(stringResource(R.string.follow_hero_t), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp))
            Text(stringResource(R.string.follow_hero_s), color = ShashaColors.FollowHeroSub, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp))
        }
        rows.forEach { r -> PreviewLine(r) }
        Spacer(Modifier.weight(1f))
        val bold = SpanStyle(color = ShashaColors.TextBody, fontWeight = FontWeight.Bold)
        val a = stringResource(R.string.follow_mode_all)
        val b = stringResource(R.string.follow_mode_big)
        val c = stringResource(R.string.follow_mode_mine)
        val tip = stringResource(R.string.follow_tip, "\u0001", "\u0002", "\u0003")
        Text(
            buildAnnotatedString {
                tip.forEach { ch ->
                    when (ch) {
                        '\u0001' -> withStyle(bold) { append(a) }
                        '\u0002' -> withStyle(bold) { append(b) }
                        '\u0003' -> withStyle(bold) { append(c) }
                        else -> append(ch)
                    }
                }
            },
            color = ShashaColors.FollowRowSub, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp, lineHeight = 10.5.sp),
        )
    }
}

private val Kicker = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = .14.em)

@Composable
private fun ColumnScope.PreviewLine(r: PreviewRow) {
    Row(
        Modifier.fillMaxWidth().background(ShashaColors.FollowTile, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.width(3.dp).height(15.dp).background(r.color, RoundedCornerShape(1.5.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(r.title, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.sp))
            Text(r.sub, color = ShashaColors.FollowRowSub, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp))
        }
        if (r.badge.isNotEmpty()) Text(r.badge.uppercase(), color = r.color, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.sp, letterSpacing = .08.em))
    }
}
