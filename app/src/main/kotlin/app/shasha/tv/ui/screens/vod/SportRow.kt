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
 * 10.1 sport rows, as on the owner's board 3.3 (Home · big Saturday, 2026-12-09): the first sport is the sport's
 * name with its chips, then 149×85.5 dp [GameCard]s; every later sport is the compact strip ([SportStrip]).
 */

/** A first-row game card ([GameCard]): 298×171 px. */
internal val GAME_CARD_W = 149.dp
internal val SPORT_CARD_H = 85.5.dp

/** A strip card ([StripGameCard]): 340×83 px. */
internal val STRIP_CARD_H = 41.5.dp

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
            row.filters.forEach { f -> HomeChip(filterLabel(f, row), f == selected, { onSelect(f) }) }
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

/** What a filter leaves when it has no games (only reachable through a stale chip after a refresh). */
@Composable
fun SportRowEmpty() {
    Box(Modifier.width(260.dp).height(SPORT_CARD_H), contentAlignment = Alignment.CenterStart) {
        Text(stringResource(R.string.sr_none), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
    }
}

/** 3.3's second row: the sport's name and how many games it shows, on the start side of its strip of cards. */
@Composable
fun SportStripLabel(row: SportRowUi) {
    Column(Modifier.width(100.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(painterResource(R.drawable.ic_rail_sports), contentDescription = null, tint = ShashaColors.Live, modifier = Modifier.size(11.dp))
            Text(stringResource(sportName(row.sport)), color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp))
        }
        val n = row.games.size
        Text(androidx.compose.ui.res.pluralStringResource(R.plurals.home_strip_games, n, n), color = ShashaColors.GameCardMeta, maxLines = 2,
            style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp))
    }
}

