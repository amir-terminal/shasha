package app.shasha.tv.ui.screens.vod

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.FighterTape
import app.shasha.core.sports.GameTag
import app.shasha.core.sports.Tape
import app.shasha.core.sports.Team
import app.shasha.tv.R
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

/*
 * 10.2 Home · Fight night (HomeTonight.dc.html, isFight; design px ÷ 2): the kicker with the fighter you follow,
 * the card line in gold, "Oliveira vs Lopes", main card and main event times, the tale of the tape, Watch / Alert me
 * at walkouts / Full card; the two fighters facing off on the right (the provider's photos, allowed by the owner
 * 2026-12-10; the design's silhouettes when there is none), over a red-lit octagon.
 */

/**
 * What the fight hero knows beyond the bout: when the main card starts, about when the main event walks out (the
 * card's main-card bouts at ~25 min each), the full tale of the tape and each fighter's photo and belt.
 */
data class FightNight(
    val mainCardMs: Long,
    val mainEventMs: Long? = null,
    val tape: Tape? = null,
    val homePhoto: String? = null,
    val awayPhoto: String? = null,
    val homeChampion: Boolean = false,
    val awayChampion: Boolean = false,
)

/** "Charles Oliveira" → "Oliveira" (the design's title uses surnames). */
private fun surname(name: String) = name.trim().substringAfterLast(' ').ifEmpty { name }

@Composable
fun FightHero(
    slide: HeroSlide, night: FightNight?, time: (Long) -> String, mainButton: FocusRequester, reminded: Boolean?,
    onWatch: () -> Unit, onRemind: () -> Unit, onFullCard: () -> Unit, onMore: () -> Unit, onNext: (() -> Unit)?,
) {
    val g = slide.item.game
    val tape = night?.tape ?: g.tape
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(top = 75.dp).width(410.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val (soft, line) = slide.soft()
            Text(kicker(slide, time).uppercase(), color = slide.tint(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.12.em),
                modifier = Modifier.background(soft, RoundedCornerShape(50)).border(0.5.dp, line, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 3.5.dp).widthIn(max = 380.dp))
            // "UFC 335 · Main event · Lightweight" from the feed; a title fight says so.
            val card = listOfNotNull(g.round ?: g.competition, stringResource(R.string.mn_tag_title).takeIf { GameTag.TITLE_FIGHT in g.tags && g.round?.contains("title", true) != true })
                .joinToString(" · ").uppercase()
            Text(card, color = ShashaColors.FightCardLine, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp, letterSpacing = 0.16.em))
            val vs = stringResource(R.string.game_vs)
            val title = buildAnnotatedString {
                append(surname(g.home.name)); append(" ")
                withStyle(SpanStyle(color = ShashaColors.FightVs)) { append(vs) }
                append(" "); append(surname(g.away.name))
            }
            Text(title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = if (title.length > 20) 34.sp else 42.sp, letterSpacing = (-0.03).em))
            Times(night, g.kickoffMs, g.venue, time)
            tape?.let { TapeGrid(it) }
        }
        Box(Modifier.padding(top = HERO_BUTTONS_TOP)) { FightButtons(slide, reminded, mainButton, onWatch, onRemind, onFullCard, onMore, onNext) }
        FaceOff(g.home, g.away, night, tape, Modifier.padding(start = 520.dp, top = 55.dp))
    }
}

/** "Main card 03:00   Main event ≈ 04:30 your time   T-Mobile Arena, Las Vegas". */
@Composable
private fun Times(night: FightNight?, startMs: Long, venue: String?, time: (Long) -> String) {
    val big = SpanStyle(color = ShashaColors.TextPrimary, fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    @Composable
    fun timed(res: Int, ms: Long) = buildAnnotatedString {
        val text = stringResource(res, "\u0000")
        val at = text.indexOf('\u0000')
        append(text.substring(0, at)); withStyle(big) { append(time(ms)) }; append(text.substring(at + 1))
    }
    val parts = buildList {
        if (night != null) {
            add(timed(R.string.fn_main_card, night.mainCardMs))
            night.mainEventMs?.let { add(timed(R.string.fn_main_event, it)) }
        } else add(timed(R.string.fn_starts, startMs))
        venue?.let { add(buildAnnotatedString { append(it) }) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        parts.forEach { Text(it, color = ShashaColors.FightTimes, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp)) }
    }
}

/** RECORD, HEIGHT, REACH, STANCE: "a · b" for each, only the ones the provider gave. */
@Composable
private fun TapeGrid(t: Tape) {
    val rows = listOf<Pair<Int, (FighterTape) -> String?>>(
        R.string.fn_record to { it.record }, R.string.fn_height to { it.height }, R.string.fn_reach to { it.reach }, R.string.fn_stance to { it.stance },
    ).filter { (_, f) -> f(t.home) != null || f(t.away) != null }
    if (rows.isEmpty()) return
    Row(Modifier.widthIn(max = 380.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        rows.forEach { (label, f) ->
            Column(Modifier.weight(if (label == R.string.fn_stance || label == R.string.fn_record) 1.3f else 0.85f).background(ShashaColors.FightTapeTile, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(label), color = ShashaColors.FightTapeLabel, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp, letterSpacing = 0.12.em))
                Text(buildAnnotatedString {
                    append(f(t.home) ?: "—")
                    withStyle(SpanStyle(color = ShashaColors.FightTapeDot, fontWeight = FontWeight.Medium)) { append(" · ") }
                    append(f(t.away) ?: "—")
                }, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
            }
        }
    }
}

@Composable
private fun FightButtons(
    slide: HeroSlide, reminded: Boolean?, mainButton: FocusRequester,
    onWatch: () -> Unit, onRemind: () -> Unit, onFullCard: () -> Unit, onMore: () -> Unit, onNext: (() -> Unit)?,
) {
    val best = slide.item.best
    var lastFocused by remember { mutableStateOf(false) }
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) Key.DirectionRight else Key.DirectionLeft
    Row(
        Modifier.onPreviewKeyEvent { e -> if (onNext != null && lastFocused && e.type == KeyEventType.KeyDown && e.key == forward) { onNext(); true } else false },
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        HomePlay(best?.let { stringResource(R.string.mn_watch_on, it.channel.name) } ?: stringResource(R.string.home_match_centre),
            if (best != null) onWatch else onMore, Modifier.focusRequester(mainButton))
        // A reminder needs a channel: without one there is nothing to alert to.
        if (reminded != null) HomeSecondary(stringResource(if (reminded) R.string.fn_alert_on else R.string.fn_alert), onRemind)
        HomeSecondary(stringResource(R.string.fn_full_card), onFullCard, Modifier.onFocusChanged { lastFocused = it.isFocused })
    }
}

/** The fighters facing off (400×560 px each), the glowing VS between them, "OLIVEIRA · CHAMPION" under each. */
@Composable
private fun FaceOff(home: Team, away: Team, night: FightNight?, tape: Tape?, modifier: Modifier) {
    Box(modifier.size(380.dp, 280.dp)) {
        // Photos stand side by side (overlapping, one frame would cover the other); silhouettes overlap as drawn.
        val apart = night?.homePhoto != null || night?.awayPhoto != null
        Fighter(night?.homePhoto, red = true, Modifier.align(Alignment.BottomStart).offset(x = if (apart) 0.dp else 10.dp).then(if (apart) Modifier.width(186.dp) else Modifier))
        Fighter(night?.awayPhoto, red = false, Modifier.align(Alignment.BottomEnd).offset(x = if (apart) 0.dp else (-10).dp).then(if (apart) Modifier.width(186.dp) else Modifier))
        // The glow behind VS, drawn rather than a text shadow (which was cut off at the text's box).
        Canvas(Modifier.align(Alignment.Center).offset(y = (-15).dp).size(120.dp)) {
            drawCircle(Brush.radialGradient(listOf(ShashaColors.FightVs.copy(alpha = .55f), Color.Transparent), center, size.minDimension / 2))
        }
        Text(stringResource(R.string.fn_vs), color = ShashaColors.TextPrimary, modifier = Modifier.align(Alignment.Center).offset(y = (-15).dp),
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 38.sp))
        val champion = stringResource(R.string.fn_champion)
        fun caption(t: Team, belt: Boolean, f: FighterTape?) = listOfNotNull(surname(t.name), if (belt) champion else f?.record).joinToString(" · ").uppercase()
        val style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.14.em)
        Text(caption(home, night?.homeChampion == true, tape?.home), color = ShashaColors.FightRedText, maxLines = 1, style = style,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 35.dp))
        Text(caption(away, night?.awayChampion == true, tape?.away), color = ShashaColors.FightBlueText, maxLines = 1, style = style,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 30.dp))
    }
}

private val SILHOUETTE: Path = PathParser().parsePathString(
    "M200 70c44 0 72 34 72 80 0 34-14 60-34 74v22c64 10 120 36 146 80 12 22 16 60 16 100v134H0V426c0-40 4-78 16-100 26-44 82-70 146-80v-22c-20-14-34-40-34-74 0-46 28-80 72-80z",
).toPath()

/** One corner: the photo, lit from the middle in the corner's colour and fading out at the bottom; the silhouette without one. */
@Composable
private fun Fighter(photo: String?, red: Boolean, modifier: Modifier) {
    val light = if (red) ShashaColors.FightRed else ShashaColors.FightBlue
    val dark = if (red) ShashaColors.FightRedDark else ShashaColors.FightBlueDark
    val fade = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(0.55f to Color.Black, 0.98f to Color.Transparent), blendMode = BlendMode.DstIn)
    }
    Box(modifier.size(200.dp, 280.dp).then(fade)) {
        if (photo != null) {
            // The corner's light behind the fighter (the photos are cut out), strongest on the side facing the other corner.
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(if (red) size.width * .7f else size.width * .3f, size.height * .45f)
                drawCircle(Brush.radialGradient(listOf(light.copy(alpha = .45f), dark.copy(alpha = .3f), Color.Transparent), c, size.width * .75f), size.width * .75f, c)
            }
            val px = with(LocalDensity.current) { 200.dp.roundToPx() }
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(photo).size(px, px * 7 / 5).build(),
                contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
            )
        } else Canvas(Modifier.fillMaxSize()) {
            // The design's 400×560 silhouette, scaled to the slot; lit on the side facing the other corner.
            val fill = if (red) Brush.horizontalGradient(0f to ShashaColors.FightCorner, .7f to dark, 1f to light.copy(alpha = .55f), endX = 400f)
                else Brush.horizontalGradient(0f to light.copy(alpha = .55f), .3f to dark, 1f to ShashaColors.FightCorner, endX = 400f)
            scale(size.width / 400f, size.height / 560f, Offset.Zero) {
                drawPath(SILHOUETTE, fill)
                drawPath(SILHOUETTE, light.copy(alpha = .55f), style = Stroke(3f))
            }
        }
    }
}

/**
 * The Fight night backdrop: near-black with a red glow top right, a warm light from above, the octagon's outline on
 * the floor and a faint spot on it, fading to the page at the bottom and to black on the left under the text.
 */
@Composable
fun FightScene(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val sx = size.width / 1920f
        val sy = size.height / 1080f
        drawRect(ShashaColors.FightBg)
        val c = Offset((820 + 650) * sx, (-260 + 550) * sy)
        drawCircle(Brush.radialGradient(0f to ShashaColors.FightGlow, .55f to ShashaColors.FightGlowDeep, 1f to Color.Transparent, center = c, radius = 650 * sx), 650 * sx, c)
        // The light from above: a soft column (a radial glow stretched tall), no hard edges.
        val beam = Offset(1330 * sx, 0f)
        scale(1f, 5f, beam) { drawCircle(Brush.radialGradient(listOf(ShashaColors.FightBeam, Color.Transparent), beam, 130 * sx), 130 * sx, beam) }
        translate(640 * sx, 470 * sy) {
            val k = sx
            val outer = Path().apply { moveTo(330 * k, 40 * k); lineTo(1070 * k, 40 * k); lineTo(1400 * k, 200 * k); lineTo(1070 * k, 400 * k); lineTo(330 * k, 400 * k); lineTo(0f, 200 * k); close() }
            val inner = Path().apply { moveTo(420 * k, 90 * k); lineTo(980 * k, 90 * k); lineTo(1230 * k, 200 * k); lineTo(980 * k, 350 * k); lineTo(420 * k, 350 * k); lineTo(170 * k, 200 * k); close() }
            drawPath(outer, ShashaColors.FightRing.copy(alpha = .35f), style = Stroke(3 * k))
            drawPath(inner, ShashaColors.FightRing.copy(alpha = .21f), style = Stroke(1.5f * k))
        }
        val spot = Offset(1150 * sx, 540 * sy)
        drawOval(Brush.radialGradient(listOf(ShashaColors.FightFloor, Color.Transparent), spot, 450 * sx), Offset(700 * sx, 380 * sy), Size(900 * sx, 320 * sy))
        drawRect(Brush.verticalGradient(0f to Color.Transparent, .45f to ShashaColors.FightShadeSoft.copy(alpha = .2f), .62f to ShashaColors.FightShadeFloor, 1f to ShashaColors.Bg))
        drawRect(Brush.horizontalGradient(0f to ShashaColors.FightShade, .55f to ShashaColors.FightShadeSoft, 1f to Color.Transparent, endX = size.width))
    }
}
