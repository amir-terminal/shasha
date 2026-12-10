package app.shasha.tv.ui.screens.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.FieldEntry
import app.shasha.core.sports.FieldEvent
import app.shasha.core.sports.FieldSession
import app.shasha.core.sports.Follows
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.SportKind
import app.shasha.tv.R
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision

/** Rows a leaderboard shows closed and open (OK switches). */
private const val TOP = 3
private const val TOP_OPEN = 10

internal fun fieldAccent(e: FieldEvent) = if (e.sport == SportKind.GOLF) ShashaColors.SportGolf else ShashaColors.SportMotorsport

/** "FORMULA 1", "PGA TOUR" over a leaderboard, in the sport's colour (as a league's header over its games). */
@Composable
internal fun FieldHeader(e: FieldEvent) {
    val accent = fieldAccent(e)
    Row(Modifier.padding(top = 5.dp, bottom = 1.dp, start = 3.dp).semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(2.dp, 7.dp).background(accent, RoundedCornerShape(1.dp)))
        Text(e.competition.uppercase(), color = accent, maxLines = 1,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.1.em))
    }
}

@Composable
private fun stage(e: FieldEvent): String? = when (e.session) {
    FieldSession.PRACTICE_1 -> stringResource(R.string.field_practice, 1)
    FieldSession.PRACTICE_2 -> stringResource(R.string.field_practice, 2)
    FieldSession.PRACTICE_3 -> stringResource(R.string.field_practice, 3)
    FieldSession.SPRINT_QUALIFYING -> stringResource(R.string.field_sprint_qualifying)
    FieldSession.SPRINT -> stringResource(R.string.field_sprint)
    FieldSession.QUALIFYING -> stringResource(R.string.field_qualifying)
    FieldSession.RACE -> stringResource(R.string.field_race)
    null -> e.round?.let { stringResource(R.string.field_round, it) }
}

/**
 * An F1 session or a golf tournament on the day list: when, its name and stage, then the top three (ten once OK
 * opens it) with their flag, position and golf's score to par, and below them the drivers or golfers you follow.
 * Before the start the order isn't known, so it lists only yours.
 */
@Composable
internal fun FieldCard(e: FieldEvent, follows: Follows, time: (Long) -> String, modifier: Modifier) {
    var open by rememberSaveable(e.id) { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(6.dp)
    val ranked = e.status != GameStatus.SCHEDULED && e.entries.any { it.position != null }
    val top = if (ranked) e.entries.take(if (open) TOP_OPEN else TOP) else emptyList()
    val yours = e.followed(follows.teams).filter { it !in top }
    val mine = yours.isNotEmpty() || top.any { it.id in follows.teams }
    val status = when (e.status) {
        GameStatus.LIVE -> stringResource(R.string.home_game_live)
        GameStatus.FINISHED -> stringResource(R.string.field_final)
        // ESPN dates a golf tournament at midnight in the US, not its first tee time.
        GameStatus.SCHEDULED -> if (e.sport == SportKind.GOLF) stringResource(R.string.field_starts) else time(e.startMs)
    }
    val title = listOfNotNull(e.name, stage(e)).joinToString(" · ")
    val more = ranked && e.entries.size > TOP
    val action = stringResource(if (open) R.string.field_less else R.string.field_top10)
    val desc = listOf(status, title) + (top + yours).map { x -> listOfNotNull(e.place(x), x.name, x.score).joinToString(" ") }
    Column(
        modifier.fillMaxWidth().focusRing(interaction, 6.dp, scale = 1.02f).clip(shape).background(ShashaColors.SportsRow)
            .border(0.5.dp, if (mine) ShashaColors.SportsRowMine else ShashaColors.SportsRowLine, shape)
            .clickable(interaction, indication = null, role = Role.Button) { if (more) open = !open }
            .semantics { contentDescription = desc.joinToString(", ") }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(status, maxLines = 1, modifier = Modifier.width(40.dp),
                color = when (e.status) { GameStatus.LIVE -> ShashaColors.FollowKicker; GameStatus.FINISHED -> ShashaColors.SportsNote; GameStatus.SCHEDULED -> ShashaColors.TextPrimary },
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp, fontFeatureSettings = "tnum"))
            Text(title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
            e.venue?.let { Text(it, color = ShashaColors.SportsChannel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(96.dp), style = small(7.sp)) }
            if (more) Text(action, color = ShashaColors.TextPrimary, textAlign = TextAlign.Center, maxLines = 1, style = small(7.sp, FontWeight.SemiBold),
                modifier = Modifier.width(56.dp).background(ShashaColors.White10, RoundedCornerShape(999.dp)).padding(vertical = 3.5.dp))
        }
        top.forEach { EntryLine(e, it, it.id in follows.teams) }
        if (yours.isNotEmpty()) {
            if (top.isNotEmpty()) Box(Modifier.padding(start = 47.dp).fillMaxWidth().height(0.5.dp).background(ShashaColors.SportsRowLine))
            yours.forEach { EntryLine(e, it, true) }
        }
        if (top.isEmpty() && yours.isEmpty() && e.status == GameStatus.SCHEDULED) {
            Text(stringResource(R.string.field_order_later), color = ShashaColors.SportsNote, maxLines = 1, modifier = Modifier.padding(start = 47.dp), style = small(7.sp))
        }
    }
}

@Composable
private fun EntryLine(e: FieldEvent, x: FieldEntry, yours: Boolean) {
    Row(Modifier.padding(start = 47.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(e.place(x) ?: "–", color = if (x.position == 1) ShashaColors.Gold else ShashaColors.SportsVs, maxLines = 1, modifier = Modifier.width(16.dp),
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, fontFeatureSettings = "tnum"))
        Flag(x.flagUrl)
        Text(x.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            style = small(7.5.sp, if (yours) FontWeight.Bold else FontWeight.Normal))
        if (yours) Text(stringResource(R.string.field_yours), color = ShashaColors.Gold, maxLines = 1,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 5.5.sp, letterSpacing = 0.08.em),
            modifier = Modifier.background(ShashaColors.GoldSoft, RoundedCornerShape(2.5.dp)).padding(horizontal = 3.5.dp, vertical = 1.5.dp))
        Box(Modifier.weight(1f))
        x.score?.let {
            Text(it, color = ShashaColors.TextPrimary, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(32.dp),
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 8.sp, fontFeatureSettings = "tnum"))
        }
    }
}

/** The country flag the provider gives a driver or golfer (no photos), sized to its slot. */
@Composable
private fun Flag(url: String?) {
    val px = with(LocalDensity.current) { 10.dp.roundToPx() }
    Box(Modifier.size(10.dp, 7.dp).clip(RoundedCornerShape(1.dp)).background(ShashaColors.White10)) {
        if (url != null) AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(url).size(px, px).precision(Precision.INEXACT).build(),
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(10.dp, 7.dp),
        )
    }
}

private fun small(size: androidx.compose.ui.unit.TextUnit, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = BodyFamily, fontWeight = weight, fontSize = size)
