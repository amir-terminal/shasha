package app.shasha.tv.ui.screens.player.match

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.EventKind
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameEvent
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.LineupPlayer
import app.shasha.core.sports.MatchSheet
import app.shasha.core.sports.Team
import app.shasha.tv.R
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.vod.Crest
import app.shasha.tv.ui.screens.vod.tone
import app.shasha.tv.ui.theme.ShashaColors

/** Width of the Match centre panel; the video shrinks into the rest of the screen. */
val CentrePanelWidth: Dp = 330.dp

private enum class CentreTab { STATS, LINEUPS, TIMELINE }

/**
 * Match centre (05-05): a panel at the end of the screen with the score, Stats, Line-ups and a Timeline
 * (Watch moment through catch-up), while the video keeps playing beside it. ◀▶ change tab; ▶ (◀ in Arabic)
 * past the last tab hides the panel, as does Back. The caller sizes the video into the space left.
 */
@Composable
fun MatchCentre(
    g: Game,
    channelLine: String,
    canJump: Boolean,
    onJump: (GameEvent) -> Unit,
    onClose: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabFocus = remember { CentreTab.entries.map { FocusRequester() } }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    LaunchedEffect(Unit) { runCatching { tabFocus[tab].requestFocus() } }
    BackHandler(onBack = onClose)
    val hideKey = if (rtl) "◀" else "▶"
    val label = stringResource(R.string.mc_panel)

    Box(Modifier.fillMaxSize()) {
        // Under the video: channel line and how to leave.
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = 48.dp, end = CentrePanelWidth + 20.dp, bottom = 27.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(channelLine, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp, color = ShashaColors.TextRail))
            Text(stringResource(R.string.mc_bottom, hideKey), maxLines = 1, style = body(8.sp, color = ShashaColors.TextRail))
        }
        Column(
            Modifier.align(Alignment.TopEnd).width(CentrePanelWidth).fillMaxHeight().background(ShashaColors.CentrePanel)
                .padding(start = 20.dp, end = 48.dp, top = 27.dp, bottom = 22.dp)
                .semantics { contentDescription = label },
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Header(g)
            Row(
                Modifier.fillMaxWidth().background(ShashaColors.CentreTabs, RoundedCornerShape(14.dp)).padding(2.5.dp)
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val out = if (rtl) Key.DirectionLeft else Key.DirectionRight
                        val back = if (rtl) Key.DirectionRight else Key.DirectionLeft
                        when (e.key) {
                            out -> { if (tab == CentreTab.entries.lastIndex) { onClose(); true } else false }
                            back -> tab == 0 // nothing before the first tab: stay
                            Key.DirectionUp -> true
                            else -> false
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                CentreTab.entries.forEachIndexed { i, t ->
                    CentreTabPill(
                        stringResource(
                            when (t) {
                                CentreTab.STATS -> R.string.mc_tab_stats
                                CentreTab.LINEUPS -> R.string.mc_tab_lineups
                                CentreTab.TIMELINE -> R.string.mc_tab_timeline
                            },
                        ),
                        i == tab,
                        Modifier.weight(1f).focusRequester(tabFocus[i]).onFocusChanged { if (it.isFocused) tab = i },
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (CentreTab.entries[tab]) {
                    CentreTab.STATS -> StatRows(g, max = 7, gap = 9.dp, numberSize = 8.5.sp, labelSize = 8.5.sp, bar = 4.dp)
                    CentreTab.LINEUPS -> Lineups(g)
                    CentreTab.TIMELINE -> Timeline(g, canJump, onJump)
                }
            }
            Text(stringResource(R.string.mc_footer), style = body(6.5.sp, color = ShashaColors.CentreFoot))
        }
    }
}

@Composable
private fun Header(g: Game) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Side(g.home, Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${g.homeScore ?: 0} – ${g.awayScore ?: 0}", style = display(28.sp))
            Text(status(g), maxLines = 1, style = body(8.sp, FontWeight.Bold, ShashaColors.CentreStatus))
        }
        Side(g.away, Modifier.weight(1f))
    }
}

@Composable
private fun Side(t: Team, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Crest(t, 28.dp)
        Text(t.name, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis, style = body(8.5.sp, FontWeight.SemiBold))
    }
}

/** "67′ · 2nd half", or FT. */
@Composable
private fun status(g: Game): String {
    val clock = clockText(g)
    // At half-time the clock already says so ("HT").
    if (g.status != GameStatus.LIVE || !clock.endsWith("′")) return clock
    val m = g.minute ?: return clock
    return stringResource(R.string.mc_status, clock, stringResource(if (m > MatchSheet.HALF) R.string.mc_second_half else R.string.mc_first_half))
}

@Composable
private fun CentreTabPill(text: String, selected: Boolean, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Text(
        text,
        modifier.focusRing(interaction, cornerRadius = 11.dp)
            .clickable(interaction, null, role = Role.Tab) {}
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) ShashaColors.MatchTabOn else ShashaColors.CentreTabs)
            .padding(vertical = 5.5.dp),
        textAlign = TextAlign.Center, maxLines = 1,
        style = body(8.5.sp, FontWeight.SemiBold, if (selected) ShashaColors.MatchTabOnText else if (focused) ShashaColors.TextPrimary else ShashaColors.MatchTabOffText),
    )
}

/** Both elevens as lists: number, name, and their goals and cards in this game. */
@Composable
private fun Lineups(g: Game) {
    val sheets = listOf(g.home to g.lineups.firstOrNull { it.teamId == g.home.id }, g.away to g.lineups.firstOrNull { it.teamId == g.away.id })
    if (sheets.all { it.second == null }) { Empty(stringResource(R.string.ms_no_lineups)); return }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        sheets.forEach { (team, sheet) ->
            Column(Modifier.weight(1f)) {
                Text(
                    sheet?.formation?.let { "${team.short} · $it" } ?: team.short,
                    Modifier.padding(bottom = 3.dp), maxLines = 1,
                    style = body(7.sp, FontWeight.Bold, lighten(team.tone())),
                )
                sheet?.starters?.forEach { p -> PlayerLine(p, marks(g, team.id, p)) }
            }
        }
    }
}

@Composable
private fun marks(g: Game, teamId: String, p: LineupPlayer): List<Pair<String, Boolean>> =
    g.events.filter { it.teamId == teamId && MatchSheet.samePlayer(p.name, it.player) }.mapNotNull { e ->
        when (e.kind) {
            EventKind.GOAL -> stringResource(R.string.mc_mark_goal, e.minute) to true
            EventKind.YELLOW_CARD -> stringResource(R.string.mc_mark_yellow, e.minute) to false
            EventKind.RED_CARD -> stringResource(R.string.mc_mark_red, e.minute) to false
            EventKind.SUBSTITUTION -> null
        }
    }

@Composable
private fun PlayerLine(p: LineupPlayer, marks: List<Pair<String, Boolean>>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(p.number?.toString().orEmpty(), Modifier.width(12.dp), style = body(7.5.sp, FontWeight.Bold, ShashaColors.MatchKicker))
        Text(p.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.5.sp))
        marks.forEach { (t, goal) -> Text(t, maxLines = 1, style = body(6.5.sp, color = if (goal) ShashaColors.MatchGoal else ShashaColors.MatchCard)) }
    }
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(ShashaColors.MatchLine))
}

/** One timeline line: the event, the score after a goal, or the second half / kick-off markers. */
private data class Line(val minute: Int, val event: GameEvent?, val score: String?, val second: Boolean = false)

private fun lines(g: Game): List<Line> {
    var h = 0
    var a = 0
    val out = ArrayList<Line>()
    if (g.status != GameStatus.SCHEDULED) out += Line(0, null, null)
    var halfDone = false
    g.events.sortedBy { it.minute }.forEach { e ->
        if (!halfDone && e.minute > MatchSheet.HALF) { out += Line(MatchSheet.HALF + 1, null, null, second = true); halfDone = true }
        var score: String? = null
        if (e.kind == EventKind.GOAL) { if (e.teamId == g.away.id) a++ else h++; score = "$h – $a" }
        out += Line(e.minute, e, score)
    }
    if (!halfDone && MatchSheet.endMinute(g) > MatchSheet.HALF && g.status != GameStatus.SCHEDULED) out += Line(MatchSheet.HALF + 1, null, null, second = true)
    return out.sortedWith(compareByDescending<Line> { it.minute }.thenByDescending { it.event != null })
}

@Composable
private fun Timeline(g: Game, canJump: Boolean, onJump: (GameEvent) -> Unit) {
    val all = remember(g) { lines(g) }
    if (all.isEmpty()) { Empty(stringResource(R.string.ms_no_moments)); return }
    LazyColumn(Modifier.fillMaxSize()) {
        items(all, key = { "${it.minute}-${it.event?.hashCode()}-${it.second}" }) { l -> TimelineLine(g, l, canJump, onJump) }
    }
}

@Composable
private fun TimelineLine(g: Game, l: Line, canJump: Boolean, onJump: (GameEvent) -> Unit) {
    val e = l.event
    val jump = canJump && e != null && e.kind != EventKind.SUBSTITUTION
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var m = Modifier.fillMaxWidth()
    if (jump) m = m.focusRing(interaction, cornerRadius = 6.dp).clickable(interaction, null, role = Role.Button) { onJump(e!!) }
    val title = when {
        e == null && l.second -> stringResource(R.string.mc_ev_second_half)
        e == null -> stringResource(R.string.mc_ev_kickoff)
        e.kind == EventKind.GOAL -> stringResource(R.string.mc_ev_goal, l.score.orEmpty())
        e.kind == EventKind.YELLOW_CARD -> stringResource(R.string.mc_ev_yellow)
        e.kind == EventKind.RED_CARD -> stringResource(R.string.mc_ev_red)
        else -> stringResource(R.string.mc_ev_sub)
    }
    Column(m.background(if (focused) ShashaColors.MatchTabOff else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(6.dp))) {
        Row(Modifier.padding(horizontal = 3.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${l.minute.toString().padStart(2, '0')}′", Modifier.width(23.dp), style = display(9.sp, color = ShashaColors.MatchKicker))
            Box(Modifier.size(6.dp).clip(RoundedCornerShape(1.5.dp)).background(if (e != null) teamColor(g, e.teamId) else ShashaColors.MatchKicker))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.5.sp, FontWeight.SemiBold))
                if (e != null && e.player.isNotBlank()) Text(e.player, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.sp, color = ShashaColors.MatchKicker))
            }
            if (jump) {
                Text(
                    stringResource(R.string.mc_watch_moment),
                    Modifier.background(ShashaColors.CentreMomentFill, RoundedCornerShape(3.5.dp)).padding(horizontal = 5.dp, vertical = 2.5.dp),
                    maxLines = 1, style = body(6.5.sp, FontWeight.Bold, ShashaColors.MatchGoal),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(ShashaColors.MatchLine))
    }
}
