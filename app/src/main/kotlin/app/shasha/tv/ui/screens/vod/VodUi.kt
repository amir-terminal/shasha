package app.shasha.tv.ui.screens.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.model.Quality
import app.shasha.core.model.SourceKind
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.VodArt
import app.shasha.tv.ui.components.focusRing
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import app.shasha.tv.ui.theme.ArabicFamily
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors

fun qualityLabel(rank: Int): String? = Quality.entries.firstOrNull { it.rank == rank && it != Quality.UNKNOWN }?.label

/** "2h 08m" or "47 min". */
@Composable
fun runtimeLabel(minutes: Int?): String? {
    val m = minutes?.takeIf { it > 0 } ?: return null
    return if (m >= 60) stringResource(R.string.vod_runtime_hm, m / 60, m % 60) else stringResource(R.string.vod_minutes, m)
}

/** "48 min left" / "1 h 18 min left". */
@Composable
fun leftLabel(remainingMs: Long): String {
    val min = ((remainingMs + 59_999) / 60_000).toInt().coerceAtLeast(1)
    return if (min >= 60) stringResource(R.string.vod_left_hm, min / 60, min % 60) else stringResource(R.string.vod_left_m, min)
}

@Composable
fun sourceKindLabel(kind: SourceKind?): String = when (kind) {
    SourceKind.XTREAM -> "XTREAM"
    SourceKind.M3U -> "M3U"
    SourceKind.STREMIO_ADDON -> "STREMIO"
    else -> ""
}

/** Left and bottom scrims over a full-screen backdrop (03-01, 03-02, 03-04). */
@Composable
fun BoxScope.HeroScrims(bottomHeight: Dp = 280.dp) {
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to ShashaColors.HeroScrimLeft, 0.32f to ShashaColors.HeroScrimMid, 0.62f to ShashaColors.HeroScrimFade, 1f to Color.Transparent)))
    Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottomHeight)
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.55f to ShashaColors.HeroScrimBottomMid, 1f to ShashaColors.HeroScrimBottom)),
    )
}

@Composable
fun Kicker(text: String, color: Color, dot: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (dot) Box(Modifier.size(4.dp).background(color, CircleShape))
        Text(text.uppercase(), color = color, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = 1.05.sp))
    }
}

@Composable
fun HeroTitle(text: String, size: TextUnit = 46.sp, maxLines: Int = 1) {
    // Arabic letters join: letter spacing pulls them apart and threw off the measuring ("القيد" came out as "الق…").
    val arabic = text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF' }
    var lines = 1
    // Noto Sans Arabic reports a line about twice as tall as Space Grotesk's: an Arabic title takes a Latin title's
    // height (its glyphs drawn centred in it), so the meta line and buttons sit where they do on the other slides.
    val fit = if (!arabic) Modifier else Modifier.layout { m, c ->
        val p = m.measure(c.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val h = minOf(p.height, (size.toPx() * 1.1f * lines).roundToInt())
        layout(p.width, h) { p.place(0, (h - p.height) / 2) }
    }
    Text(
        text, color = ShashaColors.TextPrimary, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = fit,
        onTextLayout = { lines = it.lineCount },
        style = TextStyle(
            fontFamily = if (arabic) ArabicFamily else DisplayFamily, fontWeight = FontWeight.Bold, fontSize = size,
            lineHeight = size * 1.0f, letterSpacing = if (arabic) 0.sp else (-0.02).em(size),
        ).merge(byContent()),
    )
}

/**
 * Titles and synopses come from the user's sources in any language: lay each one out in its own direction
 * (so an English synopsis keeps its full stop at the end in Arabic), but keep it on the screen's start side.
 */
@Composable
fun byContent(): TextStyle = TextStyle(
    textDirection = TextDirection.Content,
    textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left,
)

private fun Double.em(size: TextUnit): TextUnit = (size.value * this).sp

/** "2024 • Adventure • 2h 08m [4K] My Xtream server" (03-01, 03-04). */
@Composable
fun DotMeta(parts: List<String>, tags: List<String> = emptyList(), trailing: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        val style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp)
        parts.forEachIndexed { i, p ->
            if (i > 0) Text("•", color = ShashaColors.TextSecondary.copy(alpha = 0.5f), style = style)
            Text(p, color = ShashaColors.TextSecondary, maxLines = 1, style = style)
        }
        tags.forEach { OutlineTag(it) }
        trailing?.let { Text(it, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp)) }
    }
}

@Composable
fun OutlineTag(text: String) {
    Text(
        text, color = ShashaColors.TextPrimary, maxLines = 1,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp),
        modifier = Modifier.border(0.75.dp, ShashaColors.TextPrimary.copy(alpha = 0.6f), RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/** Dark chips "2021 · Adventure · Movie · 4 streams found" (03-02, 03-03). */
@Composable
fun MetaChips(parts: List<String>, fontSize: TextUnit = 8.sp) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        parts.filter { it.isNotBlank() }.forEach {
            Text(
                it, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = fontSize),
                modifier = Modifier.background(ShashaColors.MetaChip, RoundedCornerShape(3.5.dp)).padding(horizontal = 6.dp, vertical = 2.5.dp),
            )
        }
    }
}

@Composable
fun Synopsis(text: String?, maxLines: Int, fontSize: TextUnit = 10.5.sp, width: Dp = 380.dp) {
    if (text.isNullOrBlank()) return
    Text(
        text, color = ShashaColors.TextSecondary, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontFamily = BodyFamily, fontSize = fontSize, lineHeight = fontSize * 1.5f).merge(byContent()),
        modifier = Modifier.width(width),
    )
}

/** Thin progress bar; [share] 0..1. */
@Composable
fun ProgressLine(share: Float, modifier: Modifier, height: Dp = 2.5.dp, track: Color = ShashaColors.ProgressTrack, rounded: Boolean = false) {
    val shape = if (rounded) RoundedCornerShape(height / 2) else RoundedCornerShape(0.dp)
    Box(modifier.height(height).background(track, shape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(share.coerceIn(0f, 1f)).background(ShashaColors.Accent, shape))
    }
}

private val playLabel: @Composable RowScope.(Color) -> Unit = { c -> Text("▶", color = c, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp)) }

/** White hero button with a play triangle (Resume, Play S2·E3). */
@Composable
fun HeroPlay(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ShashaButton(
        text, onClick, modifier, kind = ButtonKind.Primary,
        padding = PaddingValues(horizontal = 17.dp, vertical = 8.5.dp), fontSize = 10f, radius = 7.dp, leading = playLabel,
    )
}

@Composable
fun HeroSecondary(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    ShashaButton(text, onClick, modifier, kind = ButtonKind.Secondary, padding = PaddingValues(horizontal = 15.dp, vertical = 8.5.dp), fontSize = 10f, radius = 7.dp, enabled = enabled)
}

/** Round "+" / "✓" My list button (31 dp). */
@Composable
fun ListButton(inList: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val label = stringResource(if (inList) R.string.vod_remove_from_list else R.string.vod_add_to_list)
    Box(
        modifier.size(31.dp).focusRing(interaction, 15.5.dp)
            .background(if (focused) ShashaColors.ButtonSecondaryFocusedBg else ShashaColors.ButtonSecondaryBg, CircleShape)
            .border(0.5.dp, ShashaColors.GlassBorder, CircleShape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(if (inList) "✓" else "+", color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp))
    }
}

/** Small dark badge on artwork ("XTREAM · MOVIE", "4K", "NEW"). */
@Composable
fun ArtBadge(text: String, modifier: Modifier = Modifier, color: Color = ShashaColors.TextPrimary) {
    Text(
        text, color = color, maxLines = 1,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.sp, letterSpacing = 0.36.sp),
        modifier = modifier.background(ShashaColors.CardBadge, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/**
 * 16:9 card with artwork, a bottom scrim, title and meta, an optional badge and progress
 * (Continue watching 190×107, Discover 150×84.5).
 */
@Composable
fun LandscapeCard(
    title: String,
    meta: String?,
    image: String?,
    key: String,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    progress: Float? = null,
    radius: Dp = 7.dp,
    titleSize: TextUnit = 9.sp,
    onFocused: () -> Unit = {},
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    Box(
        modifier.size(width, height).focusRing(interaction, radius, scale = 1.04f).clip(RoundedCornerShape(radius))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(title, meta, badge).joinToString(", ") },
    ) {
        VodArt(image, key, poster = false, width, height, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to ShashaColors.CardScrim)))
        badge?.let { ArtBadge(it, Modifier.padding(start = 8.dp, top = 7.dp)) }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 8.dp, end = 8.dp, bottom = if (progress != null) 9.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = titleSize))
            meta?.let { Text(it, color = ShashaColors.TextCardMeta, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp)) }
        }
        progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomStart).fillMaxWidth()) }
    }
}

/** 2:3 poster for the Movies & series grid (03-03). */
@Composable
fun PosterCard(
    title: String,
    image: String?,
    key: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    progress: Float? = null,
    width: Dp = 89.dp,
    onFocused: () -> Unit = {},
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    Box(
        modifier.aspectRatio(2f / 3f).focusRing(interaction, 7.dp, scale = 1.04f).clip(RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(title, badge).joinToString(", ") },
    ) {
        VodArt(image, key, poster = true, width, width * 1.5f, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to ShashaColors.PosterScrim)))
        badge?.let { ArtBadge(it, Modifier.padding(start = 5.dp, top = 5.dp)) }
        Column(Modifier.align(Alignment.BottomStart).padding(7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = ShashaColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp, lineHeight = 9.5.sp))
            progress?.let { ProgressLine(it, Modifier.fillMaxWidth(), height = 2.dp, track = ShashaColors.MetaChip, rounded = true) }
        }
    }
}

/** Centered message for loading, empty and error states inside a page. */
@Composable
fun BoxScope.PageMessage(title: String, body: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(Modifier.align(Alignment.Center).width(380.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp))
        body?.let { Text(it, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp, lineHeight = 13.sp), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        if (action != null && onAction != null) {
            val fr = remember { androidx.compose.ui.focus.FocusRequester() }
            ShashaButton(action, onAction, Modifier.padding(top = 4.dp).focusRequester(fr), kind = ButtonKind.Primary, padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), fontSize = 9.5f, radius = 7.dp)
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(32); runCatching { fr.requestFocus() } }
        }
    }
}

