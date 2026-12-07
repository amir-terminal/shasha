package app.shasha.tv.ui.screens.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.RowFilter
import app.shasha.core.sports.Team
import app.shasha.tv.R
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle as DayStyle

/*
 * 10.1 sport rows (HomeTonight.dc.html › section "Football", design px ÷ 2): the sport's name with its chips on
 * one line, then game cards 268 px wide with the league's colour down the edge.
 */

/** Width and height of a sport row's card, and of its View all tile. */
internal val SPORT_CARD_W = 134.dp
internal val SPORT_CARD_H = 74.dp

/** The row's header: sport icon and name, then the chips (OK picks one; the cards follow it). */
@Composable
fun SportRowHeader(row: SportRowUi, selected: RowFilter, onSelect: (RowFilter) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(painterResource(R.drawable.ic_rail_sports), contentDescription = null, tint = ShashaColors.TextPrimary, modifier = Modifier.size(12.dp))
            Text(stringResource(sportName(row.sport)), color = ShashaColors.TextPrimary, maxLines = 1,
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            row.filters.forEach { f -> HomeChip(filterLabel(f, row), f == selected, { onSelect(f) }, live = f == RowFilter.Live) }
        }
    }
}

@Composable
private fun filterLabel(f: RowFilter, row: SportRowUi): String = when (f) {
    RowFilter.All -> stringResource(R.string.sr_all)
    RowFilter.Live -> stringResource(R.string.sr_live)
    RowFilter.MyTeams -> stringResource(R.string.sr_my_teams)
    is RowFilter.League -> leagueName(f.competitionId, row.games.firstOrNull { it.game.competitionId == f.competitionId }?.game)
}

/** "La Liga" from the catalog, else the provider's name without its country ("Spain · La Liga" → "La Liga"). */
internal fun leagueName(id: String?, g: Game?): String =
    id?.let { FollowCatalog.byId(it)?.name } ?: g?.competition?.substringAfterLast(" · ").orEmpty()

/** The league's colour on dark: the catalog's accent, else the app's accent. */
internal fun leagueAccent(g: Game): Color = g.competitionId?.let { FollowCatalog.byId(it) }?.let { Color(it.accent.toInt()) } ?: ShashaColors.Accent

/**
 * A sport row's game card (268 px): league colour down the edge, league name and status on top, the two teams
 * with scores in one column, and the channel showing it.
 */
@Composable
fun SportGameCard(item: GameItem, time: (Long) -> String, nowMs: Long, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    val g = item.game
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val shape = RoundedCornerShape(8.dp)
    val accent = leagueAccent(g)
    val league = leagueName(g.competitionId, g)
    val status = status(g, time, nowMs)
    val channel = item.best?.channel?.name ?: stringResource(R.string.sr_no_channel)
    val desc = stringResource(R.string.home_score_desc, g.home.name, g.homeScore?.toString() ?: "", g.away.name, g.awayScore?.toString() ?: "")
    Box(
        modifier.width(SPORT_CARD_W).height(SPORT_CARD_H)
            .focusRing(interaction, 8.dp, scale = 1.05f).clip(shape)
            .background(ShashaColors.SportCardBg)
            .border(0.5.dp, ShashaColors.SportCardLine, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOf(desc, league, status, channel).joinToString(", ") },
    ) {
        Box(Modifier.width(2.dp).fillMaxHeight().background(accent))
        Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 7.dp, bottom = 7.dp), verticalArrangement = Arrangement.spacedBy(4.5.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(league.uppercase(), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.06.em))
                val live = g.status == GameStatus.LIVE
                Text(status, color = if (live) ShashaColors.Bg else ShashaColors.SportStatusText, maxLines = 1,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp),
                    modifier = Modifier.padding(start = 4.dp).background(if (live) ShashaColors.FollowKicker else ShashaColors.White10, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.5.dp))
            }
            Side(g.home, g.homeScore)
            Side(g.away, g.awayScore)
            Text(channel, color = ShashaColors.FollowRowSub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp))
        }
    }
}

/** "LIVE 71′", "21:00", "Sun 18:30" for another day, "FT". */
@Composable
private fun status(g: Game, time: (Long) -> String, nowMs: Long): String = when (g.status) {
    GameStatus.LIVE -> listOfNotNull(stringResource(R.string.home_game_live), g.clock ?: g.minute?.let { "$it′" }).joinToString(" ")
    GameStatus.FINISHED -> stringResource(R.string.home_game_ft)
    GameStatus.SCHEDULED -> {
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(g.kickoffMs).atZone(zone).toLocalDate()
        if (day == Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()) time(g.kickoffMs)
        else day.dayOfWeek.getDisplayName(DayStyle.SHORT, LocalConfiguration.current.locales[0]) + " " + time(g.kickoffMs)
    }
}

/** A team: crest, name, and the score ending at the card's edge (both scores in one column). */
@Composable
private fun Side(team: Team, score: Int?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Crest(team, 11.dp)
        Text(team.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
        Text(score?.toString() ?: "", color = ShashaColors.TextPrimary, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.widthIn(min = 12.dp),
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp, fontFeatureSettings = "tnum"))
    }
}

/** What a filter leaves when it has no games (only reachable through a stale chip after a refresh). */
@Composable
fun SportRowEmpty() {
    Box(Modifier.width(260.dp).height(SPORT_CARD_H), contentAlignment = Alignment.CenterStart) {
        Text(stringResource(R.string.sr_none), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
    }
}
