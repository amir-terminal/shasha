package app.shasha.tv.ui.screens.vod

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.data.ContinueItem
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.VodArt
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaColors

/*
 * Home pieces drawn from the agreed boards (Home-Full, Home-Sports, Home-Film, Home-News). Design px ÷ 2.
 * Home keeps its own pill buttons: Details (03-04) still uses the square-cornered hero buttons.
 */

/** Leading icon of a Home pill button. */
enum class PillIcon { Play, Sound }

/** White pill (Play 68 px / Watch live 60 px tall). */
@Composable
fun HomePlay(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, big: Boolean = false, icon: PillIcon = PillIcon.Play) {
    val h = if (big) 34.dp else 30.dp
    ShashaButton(
        text, onClick, modifier.height(h), kind = ButtonKind.Primary,
        padding = PaddingValues(start = if (big) 15.dp else 12.dp, end = if (big) 19.dp else 15.dp), fontSize = if (big) 11f else 10f, radius = h / 2,
        leading = { c -> PillGlyph(icon, c, if (big) 12.dp else 10.dp) },
    )
}

/** Glass pill (More info, Match centre, Guide…). */
@Composable
fun HomeSecondary(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, big: Boolean = false) {
    val h = if (big) 32.dp else 30.dp
    ShashaButton(text, onClick, modifier.height(h), kind = ButtonKind.Secondary, padding = PaddingValues(horizontal = if (big) 15.dp else 13.dp), fontSize = 10f, radius = h / 2)
}

@Composable
private fun RowScope.PillGlyph(icon: PillIcon, color: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        when (icon) {
            PillIcon.Play -> drawPath(Path().apply { moveTo(this@Canvas.size.width * 0.18f, 0f); lineTo(this@Canvas.size.width, this@Canvas.size.height / 2); lineTo(this@Canvas.size.width * 0.18f, this@Canvas.size.height); close() }, color)
            PillIcon.Sound -> {
                val w = this.size.width
                val h = this.size.height
                drawPath(Path().apply { moveTo(0f, h * 0.36f); lineTo(w * 0.28f, h * 0.36f); lineTo(w * 0.55f, h * 0.12f); lineTo(w * 0.55f, h * 0.88f); lineTo(w * 0.28f, h * 0.64f); lineTo(0f, h * 0.64f); close() }, color)
                drawArc(color, -50f, 100f, false, topLeft = Offset(w * 0.45f, h * 0.22f), size = androidx.compose.ui.geometry.Size(w * 0.45f, h * 0.56f), style = Stroke(w * 0.1f, cap = StrokeCap.Round))
            }
        }
    }
}

/**
 * Row header: title (Space Grotesk 28 px), a muted reason, and "View all ›" on the far side when the row leads
 * somewhere. The link is a label; the row's last card does the same thing, so a remote can reach it.
 */
@Composable
fun RowHeader(title: String, reason: String? = null, link: String? = null) {
    Row(Modifier.fillMaxWidth().padding(end = 48.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp))
        // The reason takes the rest of the line, so the link always sits at the far edge.
        Text(reason.orEmpty(), color = ShashaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp), modifier = Modifier.weight(1f).padding(bottom = 1.dp))
        if (link != null) {
            Text(link, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp), modifier = Modifier.padding(bottom = 1.dp))
        }
    }
}

/** Chapter opener (Home-Full): dot + spaced caps label + a rule in the chapter colour, then one plain sentence. */
@Composable
fun ChapterOpener(label: String, line: String?, color: Color, live: Boolean) {
    Column(Modifier.fillMaxWidth().padding(top = 28.dp, end = 48.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (live) PulseDot(6.dp, color) else Box(Modifier.size(6.dp).background(color, CircleShape))
            Text(label, color = color, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.sp, letterSpacing = 0.16.em))
            Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(0f to color.copy(alpha = 0.5f), 0.7f to Color.Transparent)))
        }
        line?.let { Text(it, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp)) }
    }
}

/** Continue watching (190×107): time left top-left, play top-right, title and episode bottom-left, source bottom-right, progress. */
@Composable
fun ContinueCard(c: ContinueItem, sub: String, source: String, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val p = c.progress
    val left = if (p.positionMs <= 0) stringResource(R.string.home_up_next) else leftLabel(c.remainingMs)
    Box(
        modifier.size(190.dp, 107.dp).focusRing(interaction, 8.dp, scale = 1.04f).clip(RoundedCornerShape(8.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOf(p.title, sub, left).joinToString(", ") },
    ) {
        VodArt(p.backdrop, c.ref.key, poster = false, 190.dp, 107.dp, Modifier.fillMaxSize(), fallback = p.poster)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to ShashaColors.CardScrim)))
        Text(left, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp),
            modifier = Modifier.padding(start = 7.dp, top = 7.dp).background(ShashaColors.Glass88, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
        Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 7.dp).size(20.dp).background(ShashaColors.ButtonPrimaryBg, CircleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(8.dp)) { drawPath(Path().apply { moveTo(size.width * 0.18f, 0f); lineTo(size.width, size.height / 2); lineTo(size.width * 0.18f, size.height); close() }, ShashaColors.ButtonPrimaryFg) }
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(remember(p.title) { app.shasha.core.service.DisplayNames.title(p.title) }, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp).merge(byContent()))
                Text(sub, color = ShashaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
            }
            if (source.isNotEmpty()) Text(source, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(ShashaColors.White20)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(c.share.coerceIn(0f, 1f)).background(ShashaColors.Accent))
        }
    }
}

/** Live channel card (170×100): dimmed art, channel badge and name, pulsing dot, what's on with an orange progress line. */
@Composable
fun LiveChannelCard(item: ChannelNow, nowMs: Long, time: (Long) -> String, onClick: () -> Unit, onFocused: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val c = item.channel
    Box(
        Modifier.size(170.dp, 100.dp).focusRing(interaction, 8.dp, scale = 1.04f).clip(RoundedCornerShape(8.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(c.name, item.now?.title).joinToString(", ") },
    ) {
        VodArt(null, c.key, poster = false, 170.dp, 100.dp, Modifier.fillMaxSize().alpha(0.75f))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to ShashaColors.Bg.copy(alpha = 0.35f), 1f to ShashaColors.Bg.copy(alpha = 0.92f))))
        Row(Modifier.padding(start = 7.dp, top = 7.dp, end = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ChannelLogo(c, 18.dp, 3.5.dp, 5.5.sp)
            Text((if (c.number > 0) "${c.number} · " else "") + c.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp))
        }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 8.dp)) { PulseDot(5.dp) }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            // No guide: say so once instead of repeating the channel name as a programme title.
            if (item.now != null) Text(item.now.title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.5.sp).merge(byContent()))
            else Text(stringResource(R.string.home_no_guide), color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
            item.now?.let { n ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(time(n.startMs) + " – " + time(n.stopMs), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
                    Box(Modifier.weight(1f).height(2.dp).background(ShashaColors.White20, RoundedCornerShape(1.dp))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(n.progress(nowMs)).background(ShashaColors.Live, RoundedCornerShape(1.dp)))
                    }
                }
            }
        }
    }
}

/** Poster without a caption (98×147): the art is the title; TalkBack reads it. */
@Composable
fun HomePoster(item: LibraryItem, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier, badge: String? = null, badgeBg: Color = ShashaColors.Glass88, badgeFg: Color = ShashaColors.TextPrimary) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    Box(
        modifier.size(98.dp, 147.dp).focusRing(interaction, 7.dp, scale = 1.05f).clip(RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(item.title, item.year?.toString()).joinToString(", ") },
    ) {
        VodArt(item.poster, item.ref.key, poster = true, 98.dp, 147.dp, Modifier.fillMaxSize(), fallback = item.backdrop)
        badge?.let { Text(it, color = badgeFg, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp),
            modifier = Modifier.padding(start = 6.dp, top = 6.dp).background(badgeBg, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp)) }
    }
}

/** End of a row: the same place "View all ›" in the header points to, reachable with the remote. */
@Composable
fun ViewAllTile(width: Dp, height: Dp, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val label = stringResource(R.string.home_view_all_tile)
    Box(
        Modifier.size(width, height).focusRing(interaction, 8.dp, scale = 1.04f).clip(RoundedCornerShape(8.dp))
            .background(ShashaColors.White7).border(0.5.dp, ShashaColors.White10, RoundedCornerShape(8.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(label + " ›", color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
    }
}

/**
 * Carousel lines under the hero (Home-Film): the active line is longer and fills over the slide's time,
 * the others are short; then "1 / 5". Reduce motion: the active line is simply full.
 */
@Composable
fun CarouselStrip(count: Int, index: Int, slideMs: Long, running: Boolean, modifier: Modifier = Modifier) {
    val still = LocalReduceMotion.current
    val fill = remember(index) { Animatable(0f) }
    LaunchedEffect(index, running, still) {
        if (still || !running) { fill.snapTo(if (still) 1f else fill.value); return@LaunchedEffect }
        fill.animateTo(1f, tween(((1f - fill.value) * slideMs).toInt().coerceAtLeast(1), easing = LinearEasing))
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(count) { i ->
            val active = i == index
            Box(Modifier.width(if (active) 48.dp else 18.dp).height(2.5.dp).clip(RoundedCornerShape(1.5.dp)).background(ShashaColors.White20)) {
                if (active) Box(Modifier.fillMaxHeight().fillMaxWidth(fill.value).background(ShashaColors.TextPrimary))
            }
        }
        Text(stringResource(R.string.home_carousel_count, index + 1, count), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp), modifier = Modifier.padding(start = 2.dp))
    }
}

/** Dots after the game hero's buttons: one long line for the game shown, short dots for the others. */
@Composable
fun HeroDots(count: Int, index: Int, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { i ->
            Box(Modifier.width(if (i == index) 16.dp else 3.dp).height(3.dp).background(if (i == index) ShashaColors.TextPrimary else ShashaColors.White20, RoundedCornerShape(1.5.dp)))
        }
    }
}

/** "Next up in the carousel" (Home-Film, right side): the next slide's art and title. */
@Composable
fun NextUpCard(title: String, sub: String?, image: String?, key: String, modifier: Modifier = Modifier) {
    Column(modifier.width(190.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(stringResource(R.string.home_next_up), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.12.em))
        Row(
            Modifier.fillMaxWidth().background(ShashaColors.Glass88, RoundedCornerShape(9.dp)).border(0.5.dp, ShashaColors.White7, RoundedCornerShape(9.dp)).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            VodArt(image, key, poster = false, 75.dp, 42.dp, Modifier.size(75.dp, 42.dp).clip(RoundedCornerShape(6.dp)))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = ShashaColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, lineHeight = 12.sp).merge(byContent()))
                sub?.let { Text(it, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp)) }
            }
        }
    }
}

/** Top-right of Home (boards): the clock and the profile's avatar. */
@Composable
fun ProfileDot(initial: String, tone: Color, ink: Color) {
    Box(Modifier.size(22.dp).background(tone, CircleShape), contentAlignment = Alignment.Center) {
        Text(initial, color = ink, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
    }
}
