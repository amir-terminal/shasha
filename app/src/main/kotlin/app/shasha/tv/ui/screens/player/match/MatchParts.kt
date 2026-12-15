package app.shasha.tv.ui.screens.player.match

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.EventKind
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameEvent
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.Lineup
import app.shasha.core.sports.MatchSheet
import app.shasha.core.sports.StatKind
import app.shasha.core.sports.TableRow
import app.shasha.core.sports.Team
import app.shasha.tv.R
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.player.MatchTable
import app.shasha.tv.ui.screens.vod.statLabel
import app.shasha.tv.ui.screens.vod.tone
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors

internal fun body(size: TextUnit, weight: FontWeight = FontWeight.Normal, color: Color = ShashaColors.TextPrimary) =
    TextStyle(fontFamily = BodyFamily, fontWeight = weight, fontSize = size, color = color)

internal fun display(size: TextUnit, weight: FontWeight = FontWeight.Bold, color: Color = ShashaColors.TextPrimary) =
    TextStyle(fontFamily = DisplayFamily, fontWeight = weight, fontSize = size, color = color)

@Composable
internal fun Kicker(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier, maxLines = 1, overflow = TextOverflow.Ellipsis,
    style = body(6.5.sp, FontWeight.Bold, ShashaColors.MatchKicker).copy(letterSpacing = .14.em),
)

/** A short, centred note where a tab has nothing yet. */
@Composable
internal fun Empty(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(vertical = 6.dp), style = body(8.sp, color = ShashaColors.MatchHint))

/** The clock as the score pill shows it: "58′", the provider's clock text, FT. */
@Composable
internal fun clockText(g: Game): String = when (g.status) {
    GameStatus.FINISHED -> stringResource(R.string.ms_ft)
    else -> g.clock ?: g.minute?.let { "$it′" }.orEmpty()
}

/** Paired stat lines: the two numbers, the label, and a bar split in the teams' colours (05-05, 10.7). */
@Composable
internal fun StatRows(g: Game, max: Int, gap: Dp, numberSize: TextUnit, labelSize: TextUnit, bar: Dp) {
    val stats = g.stats.take(max)
    if (stats.isEmpty()) { Empty(stringResource(R.string.ms_no_stats)); return }
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        stats.forEach { s ->
            val fmt: (Int) -> String = { if (s.kind == StatKind.POSSESSION) "$it%" else "$it" }
            Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(fmt(s.home), Modifier.width(26.dp), style = body(numberSize, FontWeight.Bold))
                    Text(statLabel(s.kind), Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1, style = body(labelSize, color = ShashaColors.MatchKicker))
                    Text(fmt(s.away), Modifier.width(26.dp), textAlign = TextAlign.End, style = body(numberSize, FontWeight.Bold))
                }
                Row(Modifier.fillMaxWidth().height(bar), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.weight(s.homeShare.coerceIn(.02f, .98f)).fillMaxHeight().clip(RoundedCornerShape(bar / 2)).background(g.home.tone()))
                    Box(Modifier.weight((1f - s.homeShare).coerceIn(.02f, .98f)).fillMaxHeight().clip(RoundedCornerShape(bar / 2)).background(g.away.tone()))
                }
            }
        }
    }
}

/**
 * The board's momentum graph, drawn from what the feed has: the game from kick-off to now as a line, filled
 * gold, with the goals (dots) and cards (bars) on it and half-time marked.
 */
@Composable
internal fun SoFar(g: Game, modifier: Modifier = Modifier) {
    val marks = MatchSheet.marks(g)
    val half = MatchSheet.halfAt(g)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Kicker(stringResource(R.string.ms_so_far))
        Box(Modifier.fillMaxWidth().height(80.dp)) {
            Canvas(Modifier.fillMaxWidth().height(62.dp)) {
                val mid = size.height / 2
                val x = { f: Float -> if (rtl) size.width * (1f - f) else size.width * f }
                drawLine(ShashaColors.MatchAxis, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 1.dp.toPx())
                // The played part as a band, then each moment on it.
                val end = if (g.status == GameStatus.SCHEDULED) 0f else 1f
                drawRect(ShashaColors.MatchFill, topLeft = Offset(minOf(x(0f), x(end)), mid - 6.dp.toPx()), size = Size(kotlin.math.abs(x(end) - x(0f)), 12.dp.toPx()))
                half?.let { h -> drawLine(ShashaColors.MatchHint, Offset(x(h), mid - 14.dp.toPx()), Offset(x(h), mid + 14.dp.toPx()), strokeWidth = 1.dp.toPx()) }
                marks.forEach { m ->
                    val cx = x(m.at)
                    when (m.event.kind) {
                        EventKind.GOAL -> drawCircle(teamColor(g, m.event.teamId), 4.5.dp.toPx(), Offset(cx, mid))
                        EventKind.RED_CARD -> drawRect(ShashaColors.MatchRed, Offset(cx - 2.dp.toPx(), mid - 3.dp.toPx()), Size(4.dp.toPx(), 6.dp.toPx()))
                        else -> drawRect(ShashaColors.MatchCard, Offset(cx - 2.dp.toPx(), mid - 3.dp.toPx()), Size(4.dp.toPx(), 6.dp.toPx()))
                    }
                }
                // The leading edge: where the game is now.
                if (g.status == GameStatus.LIVE) {
                    val p = Path().apply { moveTo(x(1f), mid - 8.dp.toPx()); lineTo(x(1f), mid + 8.dp.toPx()) }
                    drawPath(p, ShashaColors.MatchLead, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                }
            }
            // Goal labels under their dots ("34′ GOAL").
            val goals = marks.filter { it.event.kind == EventKind.GOAL }.takeLast(4)
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().align(Alignment.BottomStart)) {
                goals.forEach { m ->
                    Text(
                        "${m.event.minute}′ ${stringResource(R.string.ms_badge_goal)}",
                        Modifier.padding(start = (maxWidth * m.at - 14.dp).coerceIn(0.dp, maxWidth - 40.dp)),
                        maxLines = 1, style = body(6.5.sp, color = ShashaColors.MatchClock),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.ms_kickoff), style = body(7.sp, color = ShashaColors.MatchHint))
            Box(Modifier.weight(1f))
            if (half != null) Text(stringResource(R.string.ms_half), style = body(7.sp, color = ShashaColors.MatchHint))
            Box(Modifier.weight(1f))
            Text(if (g.status == GameStatus.FINISHED) stringResource(R.string.ms_full) else clockText(g), style = body(7.sp, color = ShashaColors.MatchHint))
        }
    }
}

internal fun teamColor(g: Game, teamId: String): Color = if (teamId == g.away.id) g.away.tone() else g.home.tone()

internal fun teamOf(g: Game, teamId: String): Team = if (teamId == g.away.id) g.away else g.home

/** Both team sheets: "Team · 4-3-3" in the team's colour, then the eleven as chips in [columns] columns. */
@Composable
internal fun LineupColumns(g: Game, columns: Int, chipText: TextUnit) {
    val sheets = listOf(g.home to g.lineups.firstOrNull { it.teamId == g.home.id }, g.away to g.lineups.firstOrNull { it.teamId == g.away.id })
    if (sheets.all { it.second == null }) { Empty(stringResource(R.string.ms_no_lineups)); return }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
        sheets.forEach { (team, sheet) -> Sheet(team, sheet, columns, chipText, Modifier.weight(1f)) }
    }
}

@Composable
private fun Sheet(team: Team, sheet: Lineup?, columns: Int, chipText: TextUnit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            sheet?.formation?.let { stringResource(R.string.ms_lineup_title, team.name, it) } ?: team.name,
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp, FontWeight.Bold, lighten(team.tone())),
        )
        if (sheet == null) { Empty("–"); return@Column }
        sheet.starters.chunked(columns).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                line.forEach { p ->
                    Text(
                        listOfNotNull(p.position, p.name).joinToString(" "),
                        Modifier.weight(1f).background(ShashaColors.MatchChip, RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 4.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(chipText),
                    )
                }
                repeat(columns - line.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** Team colours can be too dark to read on the strip: mix them towards white. */
internal fun lighten(c: Color): Color = androidx.compose.ui.graphics.lerp(c, Color.White, if (c.luminance() < .35f) .45f else 0f)


@Composable
internal fun badgeOf(kind: EventKind?): Pair<String, Color> = when (kind) {
    EventKind.GOAL -> stringResource(R.string.ms_badge_goal) to ShashaColors.MatchGoal
    EventKind.YELLOW_CARD -> stringResource(R.string.ms_badge_card) to ShashaColors.MatchCard
    EventKind.RED_CARD -> stringResource(R.string.ms_badge_red) to ShashaColors.MatchRed
    EventKind.SUBSTITUTION -> stringResource(R.string.ms_badge_sub) to ShashaColors.MatchBadgeSub
    null -> stringResource(R.string.ms_badge_ko) to ShashaColors.MatchBadgeSub
}

@Composable
internal fun momentText(g: Game, e: GameEvent): String {
    val team = teamOf(g, e.teamId).name
    return when (e.kind) {
        EventKind.GOAL -> stringResource(if (e.penalty) R.string.ms_moment_penalty else R.string.ms_moment_goal, e.player.ifBlank { team }, team)
        EventKind.YELLOW_CARD -> stringResource(R.string.ms_moment_card, listOf(e.player, team).filter { it.isNotBlank() }.joinToString(" · "))
        EventKind.RED_CARD -> stringResource(R.string.ms_moment_red, listOf(e.player, team).filter { it.isNotBlank() }.joinToString(" · "))
        EventKind.SUBSTITUTION -> stringResource(R.string.ms_moment_sub, listOf(e.player, team).filter { it.isNotBlank() }.joinToString(" · "))
    }
}

/**
 * Key moments, newest first, with kick-off last. With [canJump] each row is focusable and OK jumps to the
 * moment through catch-up ([jumpLabel] on the row); [first] gets the first row.
 */
@Composable
internal fun MomentRows(
    g: Game, canJump: Boolean, jumpLabel: String, first: FocusRequester?, max: Int,
    minuteSize: TextUnit, textSize: TextUnit, onJump: (GameEvent) -> Unit,
) {
    val moments = MatchSheet.moments(g)
    if (moments.isEmpty() && g.status == GameStatus.SCHEDULED) { Empty(stringResource(R.string.ms_no_moments)); return }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        moments.take(max).forEachIndexed { i, e ->
            MomentRow(
                "${e.minute}′", badgeOf(e.kind), momentText(g, e), if (canJump) jumpLabel else null,
                minuteSize, textSize, if (i == 0) first else null,
            ) { onJump(e) }
        }
        if (moments.size < max && g.status != GameStatus.SCHEDULED) {
            MomentRow("0′", badgeOf(null), stringResource(R.string.ms_moment_ko), null, minuteSize, textSize, null) {}
        }
    }
}

@Composable
private fun MomentRow(
    minute: String, badge: Pair<String, Color>, text: String, jump: String?, minuteSize: TextUnit, textSize: TextUnit,
    focus: FocusRequester?, onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.dp)
    var m = Modifier.fillMaxWidth()
    if (jump != null) {
        if (focus != null) m = m.focusRequester(focus)
        m = m.focusRing(interaction, cornerRadius = 6.dp).clickable(interaction, null, role = Role.Button, onClick = onClick)
    }
    Row(
        m.background(if (focused) ShashaColors.MatchTabOff else ShashaColors.MatchRow, shape).padding(horizontal = 7.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(minute, Modifier.width(28.dp), style = display(minuteSize))
        Text(
            badge.first, Modifier.background(badge.second, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.5.dp),
            maxLines = 1, style = body(6.5.sp, FontWeight.Bold, ShashaColors.MatchBadgeText),
        )
        Text(text, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(textSize))
        if (jump != null) Text(jump, maxLines = 1, style = body(7.sp, color = ShashaColors.MatchJump))
    }
}

/** The Table tab: rows around the two teams (theirs tinted), or why there is no table. */
@Composable
internal fun TableRows(table: MatchTable, g: Game) {
    when (table) {
        MatchTable.Loading -> Empty(stringResource(R.string.ms_loading))
        MatchTable.None -> Empty(stringResource(R.string.ms_table_none))
        MatchTable.Unavailable -> Empty(stringResource(R.string.ms_table_unavailable))
        is MatchTable.NotInPlan -> Empty(
            if (table.from != null && table.to != null) stringResource(R.string.ms_table_not_in_plan, table.from, table.to)
            else stringResource(R.string.ms_table_not_in_plan_plain),
        )
        is MatchTable.Rows -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.padding(horizontal = 7.dp)) {
                Text("#", Modifier.width(18.dp), style = body(6.5.sp, FontWeight.Bold, ShashaColors.MatchKicker))
                Box(Modifier.weight(1f))
                listOf(R.string.ms_table_p, R.string.ms_table_gd, R.string.ms_table_pts).forEach {
                    Text(stringResource(it), Modifier.width(30.dp), textAlign = TextAlign.End, style = body(6.5.sp, FontWeight.Bold, ShashaColors.MatchKicker))
                }
            }
            table.rows.forEach { r -> TableLine(r, r.team.id == g.home.id || r.team.id == g.away.id) }
        }
    }
}

@Composable
private fun TableLine(r: TableRow, mine: Boolean) {
    Row(
        Modifier.fillMaxWidth().background(if (mine) ShashaColors.MatchMine else ShashaColors.MatchRow, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 3.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${r.rank}", Modifier.width(18.dp), style = body(8.sp, FontWeight.Bold, if (mine) ShashaColors.MatchLead else ShashaColors.MatchKicker))
        Box(Modifier.width(4.dp).height(10.dp).clip(CircleShape).background(r.team.tone()))
        Text(r.team.name, Modifier.weight(1f).padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp, if (mine) FontWeight.Bold else FontWeight.Normal))
        listOf("${r.played}", (if (r.goalDiff > 0) "+" else "") + r.goalDiff, "${r.points}").forEachIndexed { i, v ->
            Text(v, Modifier.width(30.dp), textAlign = TextAlign.End, style = body(8.sp, if (i == 2) FontWeight.Bold else FontWeight.Normal))
        }
    }
}
