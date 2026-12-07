package app.shasha.tv.ui.screens.vod

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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

