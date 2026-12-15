package app.shasha.tv.ui.screens.vod

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.ChannelConfidence
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.Team
import app.shasha.tv.R
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.ui.components.VodArt
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaColors

fun Team.tone(): Color = Color(color.toInt())

/** The live signature: the logo's orange dot, pulsing wherever something is live. Still with reduce motion. */
@Composable
fun PulseDot(size: Dp = 5.dp, color: Color = ShashaColors.Live) {
    val still = LocalReduceMotion.current
    // Read in the draw phase only: the ring redraws each frame without recomposing the card around it.
    val ring = if (still) null else rememberInfiniteTransition(label = "pulse").animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "ring")
    Box(Modifier.size(size).drawBehind {
        val ring = ring?.value ?: 0f
        if (ring > 0f) drawCircle(color.copy(alpha = 0.7f * (1f - ring)), radius = this.size.minDimension / 2 * (1f + ring * 1.6f))
        drawCircle(color)
    })
}

/**
 * The club's badge from the sports feed when it has one; until it loads, or if it fails, a shield in the team
 * colour with its initials.
 */
@Composable
fun Crest(team: Team, size: Dp, modifier: Modifier = Modifier) {
    val url = team.crestUrl
    // A fighter without a photo: a circle with their initials, not a club's shield.
    if (url == null && app.shasha.core.sports.FollowCatalog.isPerson(team.id)) return Initials(team, size, modifier)
    var state by remember(url) { mutableStateOf(if (url == null) CrestState.NONE else CrestState.LOADING) }
    Box(modifier.size(size, size * 1.12f), contentAlignment = Alignment.Center) {
        if (state != CrestState.SHOWN) DrawnCrest(team, size)
        if (url != null && state != CrestState.NONE) {
            val px = with(LocalDensity.current) { (size * 1.12f).roundToPx() }
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(url).size(px, px).precision(Precision.INEXACT).build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onSuccess = { state = CrestState.SHOWN },
                onError = { state = CrestState.NONE },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private enum class CrestState { NONE, LOADING, SHOWN }

/** A person without a photo: a circle in their colour with the first letters of their first and last name. */
@Composable
private fun Initials(team: Team, size: Dp, modifier: Modifier) {
    val words = team.name.split(' ', '-').filter { it.isNotBlank() }
    val letters = (listOfNotNull(words.firstOrNull(), words.drop(1).lastOrNull()).joinToString("") { it.take(1) }).uppercase().ifEmpty { team.short }
    Box(modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape).background(team.tone())
        .border(size * 0.035f, Color.White.copy(alpha = 0.5f), androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
        Text(letters, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.4f).sp))
    }
}

@Composable
private fun DrawnCrest(team: Team, size: Dp) {
    val tone = team.tone()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val p = Path().apply {
                moveTo(w * 0.5f, h * 0.02f); lineTo(w * 0.95f, h * 0.15f); lineTo(w * 0.95f, h * 0.47f)
                cubicTo(w * 0.95f, h * 0.75f, w * 0.75f, h * 0.9f, w * 0.5f, h * 0.98f)
                cubicTo(w * 0.25f, h * 0.9f, w * 0.05f, h * 0.75f, w * 0.05f, h * 0.47f)
                lineTo(w * 0.05f, h * 0.15f); close()
            }
            drawPath(p, tone)
            drawPath(p, Color.White.copy(alpha = 0.5f), style = Stroke(w * 0.035f))
        }
        if (size >= 20.dp) {
            Text(team.short, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.24f).sp))
        }
    }
}

@Composable
fun confidenceLabel(c: ChannelConfidence): Pair<String, Color> = when (c) {
    ChannelConfidence.CONFIRMED -> stringResource(R.string.home_conf_confirmed) to ShashaColors.Success
    ChannelConfidence.IN_GUIDE -> stringResource(R.string.home_conf_guide) to ShashaColors.Success
    ChannelConfidence.LIKELY -> stringResource(R.string.home_conf_likely) to ShashaColors.Warning
    ChannelConfidence.MIGHT -> stringResource(R.string.home_conf_might) to ShashaColors.TextMuted
}

/** What the card's clock shows: the minute while live, kick-off time before, FT after. */
@Composable
fun gameClock(game: Game, kickoff: String): String = when (game.status) {
    GameStatus.LIVE -> game.clock ?: game.minute?.let { "$it′" }.orEmpty()
    GameStatus.SCHEDULED -> kickoff
    GameStatus.FINISHED -> stringResource(R.string.home_game_ft)
}

/** News card (200×98): channel, what's on now from the guide, progress and what's next. Right-to-left titles stay right-aligned. */
@Composable
fun NewsCard(item: ChannelNow, nowMs: Long, time: (Long) -> String, onClick: () -> Unit, onFocused: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val shape = RoundedCornerShape(9.dp)
    val c = item.channel
    val tone = app.shasha.tv.ui.screens.live.logoTone(c.key)
    Column(
        Modifier.width(200.dp).height(98.dp).focusRing(interaction, 9.dp, scale = 1.05f).clip(shape)
            .background(Brush.linearGradient(0f to tone.copy(alpha = 0.5f), 0.55f to ShashaColors.Glass88))
            .border(0.5.dp, ShashaColors.White10, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(c.name, item.now?.title).joinToString(", ") }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ChannelLogo(c, 15.dp, 3.dp, 5.sp)
            Text((if (c.number > 0) "${c.number} · " else "") + c.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp), modifier = Modifier.weight(1f))
            Text(stringResource(R.string.home_game_live), color = ShashaColors.OnLive, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.sp),
                modifier = Modifier.background(ShashaColors.Live, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
        }
        Text(item.now?.title ?: c.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, textAlign = TextAlign.Start), modifier = Modifier.fillMaxWidth())
        item.now?.let { n ->
            ProgressLine(n.progress(nowMs), Modifier.fillMaxWidth(), height = 2.dp, rounded = true)
            Row {
                Text(time(n.startMs) + " – " + time(n.stopMs), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
                Spacer(Modifier.weight(1f))
                item.next?.let { Text(stringResource(R.string.home_next, it), color = ShashaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp), modifier = Modifier.weight(1f, fill = false)) }
            }
        }
    }
}

/** A live channel with what's on now (Live now, live sports channels): 150×84.5 art, logo, show title. */
@Composable
fun ChannelNowCard(item: ChannelNow, nowMs: Long, onClick: () -> Unit, onFocused: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val c = item.channel
    Box(
        Modifier.size(150.dp, 84.5.dp).focusRing(interaction, 7.dp, scale = 1.04f).clip(RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(c.name, item.now?.title).joinToString(", ") },
    ) {
        VodArt(null, c.key, poster = false, 150.dp, 84.5.dp, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to ShashaColors.CardScrim)))
        ChannelLogo(c, 22.dp, 5.dp, 6.sp, Modifier.padding(start = 7.dp, top = 7.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 7.dp, end = 7.dp, bottom = 7.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(item.now?.title ?: c.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp))
            Text(c.name, color = ShashaColors.TextCardMeta, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp))
        }
        item.now?.let { ProgressLine(it.progress(nowMs), Modifier.align(Alignment.BottomStart).fillMaxWidth()) }
    }
}

/** Top 10: a big outlined number behind the poster; focus fills the number. */
@Composable
fun TopTenCard(rank: Int, item: LibraryItem, onClick: () -> Unit, onFocused: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    // Home-Full: 300×310 px slot, 300 px outlined number behind a 196×294 px poster.
    Box(Modifier.width(150.dp).height(155.dp)) {
        Text(
            "$rank", modifier = Modifier.align(Alignment.BottomStart).offset(y = 26.dp),
            style = TextStyle(
                fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 150.sp, lineHeight = 150.sp, letterSpacing = (-0.06).em,
                color = if (focused) ShashaColors.TextPrimary else Color.Transparent,
                drawStyle = if (focused) null else Stroke(3f),
            ),
            color = if (focused) ShashaColors.TextPrimary else ShashaColors.TextMuted,
        )
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = 4.dp).size(98.dp, 147.dp).focusRing(interaction, 7.dp, scale = 1.05f).clip(RoundedCornerShape(7.dp))
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "$rank, ${item.title}" },
        ) {
            VodArt(item.poster, item.ref.key, poster = true, 98.dp, 147.dp, Modifier.fillMaxSize(), fallback = item.backdrop)
        }
    }
}

/** Chapter header: a coloured caps label (with the live dot for things happening now) and one plain sentence. */
@Composable
fun ChapterHeader(label: String, line: String?, color: Color, live: Boolean) {
    Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (live) PulseDot(5.dp)
        Text(label, color = color, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = 0.14.em))
        line?.let { Text(it, color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp)) }
    }
}

@Composable
fun HomeRowTitle(text: String, after: String? = null) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(text, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp))
        after?.let { Text("· $it", color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp), modifier = Modifier.padding(bottom = 1.dp)) }
    }
}

/** Status pill: LIVE (orange, pulsing), TODAY with kick-off, FT. */
@Composable
fun GamePill(game: Game, kickoff: String) {
    val (text, bg, fg) = when (game.status) {
        GameStatus.LIVE -> Triple(stringResource(R.string.home_game_live), ShashaColors.Live, ShashaColors.OnLive)
        GameStatus.SCHEDULED -> Triple(stringResource(R.string.home_game_today), ShashaColors.CategoryOn, ShashaColors.Accent)
        GameStatus.FINISHED -> Triple(stringResource(R.string.home_game_ft), ShashaColors.White14, ShashaColors.TextSecondary)
    }
    Row(
        Modifier.background(bg, RoundedCornerShape(3.5.dp)).padding(horizontal = 4.5.dp, vertical = 1.5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (game.status == GameStatus.LIVE) PulseDot(3.5.dp, ShashaColors.OnLive)
        Text(text, color = fg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp))
    }
}

/**
 * 3.3 game card (Home · big Saturday, 298×171 px → 149×85.5 dp), the owner's board of 2026-12-09: the league's
 * colour square and name, a status pill, crest · name · ★ · score per team, a progress line in the league's colour
 * (a tick at half-time for football), then the channel and what OK does. Followed games are framed in gold.
 */
@Composable
fun GameCard(item: GameItem, kickoff: String, reminded: Boolean?, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    val g = item.game
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val shape = RoundedCornerShape(8.dp)
    val accent = leagueAccent(g)
    val desc = stringResource(R.string.home_score_desc, g.home.name, g.homeScore?.toString() ?: "", g.away.name, g.awayScore?.toString() ?: "")
    // The league's light grows a little under focus instead of switching on: eased, never a jump.
    val glow by animateFloatAsState(if (focused) 0.30f else 0.16f, tween(if (LocalReduceMotion.current) 0 else 220), label = "glow")
    Column(
        modifier.width(GAME_CARD_W).height(SPORT_CARD_H)
            .focusRing(interaction, 8.dp, scale = 1.05f).clip(shape)
            .background(ShashaColors.GameCardBg)
            .drawBehind { drawRect(Brush.radialGradient(listOf(accent.copy(alpha = glow), Color.Transparent), center = androidx.compose.ui.geometry.Offset(0f, size.height), radius = size.width * 0.95f)) }
            .border(if (item.followed) 1.dp else 0.5.dp, if (item.followed) ShashaColors.Warning.copy(alpha = 0.75f) else ShashaColors.White10, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(desc, g.competition, item.best?.channel?.name).joinToString(", ") }
            .padding(start = 8.dp, end = 8.dp, top = 7.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(3.dp).background(accent, RoundedCornerShape(0.5.dp)))
            Text(leagueName(g.competitionId, g).uppercase(), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.06.em), modifier = Modifier.weight(1f))
            CardStatus(g, kickoff)
        }
        TeamLine(g.home, g.homeScore, g.home.id in item.starred)
        TeamLine(g.away, g.awayScore, g.away.id in item.starred)
        val share = when (g.status) { GameStatus.LIVE -> ((g.minute ?: (g.lengthMin * 3 / 4)).toFloat() / g.lengthMin).coerceIn(0f, 1f); GameStatus.FINISHED -> 1f; else -> 0f }
        val shown by animateFloatAsState(share, tween(if (LocalReduceMotion.current) 0 else 600), label = "progress")
        val halfTime = g.sport == app.shasha.core.sports.SportKind.FOOTBALL
        Canvas(Modifier.fillMaxWidth().height(2.dp)) {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
            drawRoundRect(ShashaColors.White12, cornerRadius = r)
            if (shown > 0f) drawRoundRect(accent, size = size.copy(width = size.width * shown), cornerRadius = r)
            if (halfTime) drawRect(ShashaColors.TextPrimary.copy(alpha = 0.6f), topLeft = androidx.compose.ui.geometry.Offset(size.width / 2 - 0.5f, -size.height), size = androidx.compose.ui.geometry.Size(1.dp.toPx(), size.height * 3))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(item.best?.channel?.name ?: leagueName(g.competitionId, g), color = ShashaColors.GameCardMeta, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp), modifier = Modifier.weight(1f))
            // What OK does: a live game plays, one still to come sets (or clears) its reminder, else its panel opens.
            val action = when {
                g.status == GameStatus.LIVE && item.best != null -> R.string.sp_act_watch
                reminded == true -> R.string.home_game_reminded
                reminded == false -> R.string.home_game_remind
                else -> R.string.sp_act_details
            }
            Text(stringResource(action), color = if (reminded == true) ShashaColors.Success else ShashaColors.Accent, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp))
        }
    }
}

/** 3.3 status pill: "● LIVE 71'" on orange, else the kick-off ("21:00") or FT on glass. */
@Composable
private fun CardStatus(g: Game, kickoff: String) {
    val live = g.status == GameStatus.LIVE
    Row(
        Modifier.background(if (live) ShashaColors.Live else ShashaColors.White14, RoundedCornerShape(999.dp)).padding(horizontal = 4.5.dp, vertical = 1.5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.5.dp),
    ) {
        if (live) PulseDot(3.dp, ShashaColors.OnLive)
        val text = if (live) listOfNotNull(stringResource(R.string.home_game_live), g.clock).joinToString(" ") else gameClock(g, kickoff)
        Text(text, color = if (live) ShashaColors.OnLive else ShashaColors.TextPrimary, maxLines = 1,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, fontFeatureSettings = "tnum"))
    }
}

/**
 * 3.3 compact strip card (the second sport, 340 px → 170 × 41.5 dp): a bar in the league's colour, a kicker, the
 * game and one line under it.
 */
@Composable
fun StripGameCard(item: GameItem, kickoff: String, reminded: Boolean?, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    val g = item.game
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val shape = RoundedCornerShape(7.dp)
    val accent = leagueAccent(g)
    val live = g.status == GameStatus.LIVE
    Row(
        modifier.width(170.dp).height(STRIP_CARD_H)
            .focusRing(interaction, 7.dp, scale = 1.05f).clip(shape)
            .background(ShashaColors.StripCardBg)
            .border(0.5.dp, accent.copy(alpha = 0.3f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(if (live) ShashaColors.Live else accent, RoundedCornerShape(1.5.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            val kicker = if (live) listOfNotNull(stringResource(R.string.home_game_live), g.clock).joinToString(" ")
                else gameClock(g, kickoff) + if (reminded == true) " · " + stringResource(R.string.home_game_reminded) else ""
            Text(kicker.uppercase(), color = if (live) ShashaColors.Live else ShashaColors.StripKicker, maxLines = 1,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp, letterSpacing = 0.08.em, fontFeatureSettings = "tnum"))
            Text(g.home.name + " " + stringResource(R.string.game_vs) + " " + g.away.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp))
            Text(listOfNotNull(leagueName(g.competitionId, g).ifBlank { null }, item.best?.channel?.name).joinToString(" · "), color = ShashaColors.StripLine, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp))
        }
    }
}

@Composable
private fun TeamLine(team: Team, score: Int?, star: Boolean) {
    // Full width, so both scores end at the card's edge, one under the other.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Crest(team, 12.dp)
        // The name gets all the room the score leaves (a spacer sharing it would cut "Real Madrid" in half).
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(team.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp), modifier = Modifier.weight(1f, fill = false))
            if (star) Text("★", color = ShashaColors.Warning, style = TextStyle(fontSize = 6.5.sp))
        }
        Text(score?.toString() ?: "", color = ShashaColors.TextPrimary, textAlign = TextAlign.End, maxLines = 1,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, fontFeatureSettings = "tnum"),
            modifier = Modifier.widthIn(min = 12.dp))
    }
}
