package app.shasha.tv.ui.screens.vod

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.GamesDay
import app.shasha.core.sports.GamesEvent
import app.shasha.core.sports.GamesPlan
import app.shasha.tv.R
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors

/*
 * 10.4 Home · Medal night (HomeTonight.dc.html, isOly; design px ÷ 2): "THE GAMES · DAY 9 · FOLLOWING QATAR",
 * "Medal night", the country's next events in a sentence, Watch the final / Live now · 6; on the right the medal
 * table line for the country and "Your sports today"; over a dawn sky with the Games' ribbons. Fed by GamesFeed,
 * which has no source yet: only the debug demo shows it. Medal alerts wait for a source (nothing to alert on).
 */

/** How a sentence names an event: the feed's phrase, else "Athletics · High jump final". */
private fun GamesEvent.named() = phrase ?: "$sport · $detail"

@Composable
fun MedalHero(
    day: GamesDay, nowMs: Long, time: (Long) -> String, mainButton: FocusRequester,
    onWatch: () -> Unit, onLive: () -> Unit, onNext: (() -> Unit)?,
) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(top = 75.dp).width(430.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.gm_kicker, day.day, day.country).uppercase(), color = ShashaColors.Games, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.12.em),
                modifier = Modifier.background(ShashaColors.GamesSoft, RoundedCornerShape(50)).border(0.5.dp, ShashaColors.GamesLine, RoundedCornerShape(50))
                    .padding(horizontal = 7.dp, vertical = 3.5.dp).widthIn(max = 400.dp))
            Text(stringResource(R.string.gm_title), color = ShashaColors.TextPrimary, maxLines = 1, modifier = Modifier.semantics { heading() },
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 44.sp, letterSpacing = (-0.03).em))
            val next = GamesPlan.yoursNext(day, nowMs)
            val line = when (next.size) {
                0 -> stringResource(R.string.gm_line_none, day.country)
                1 -> stringResource(R.string.gm_line_one, day.country, next[0].named(), time(next[0].startMs))
                else -> stringResource(R.string.gm_line_two, day.country, next[0].named(), time(next[0].startMs), next[1].named(), time(next[1].startMs))
            }
            Text(line, color = ShashaColors.GamesLineText, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 390.dp),
                style = TextStyle(fontFamily = BodyFamily, fontSize = 11.sp, lineHeight = 16.sp))
        }
        Box(Modifier.padding(top = HERO_BUTTONS_TOP)) { MedalButtons(day, nowMs, mainButton, onWatch, onLive, onNext) }
        Column(Modifier.padding(start = 502.dp, top = 75.dp).width(300.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            MedalTable(day)
            Today(day, nowMs, time)
        }
    }
}

@Composable
private fun MedalButtons(day: GamesDay, nowMs: Long, mainButton: FocusRequester, onWatch: () -> Unit, onLive: () -> Unit, onNext: (() -> Unit)?) {
    var lastFocused by remember { mutableStateOf(false) }
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) Key.DirectionRight else Key.DirectionLeft
    val live = GamesPlan.liveCount(day)
    Row(
        Modifier.onPreviewKeyEvent { e -> if (onNext != null && lastFocused && e.type == KeyEventType.KeyDown && e.key == forward) { onNext(); true } else false },
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val final = GamesPlan.nextFinal(day, nowMs) != null
        HomePlay(stringResource(if (final) R.string.gm_watch_final else R.string.gm_watch_live), onWatch,
            Modifier.focusRequester(mainButton).onFocusChanged { if (live == 0) lastFocused = it.isFocused })
        if (live > 0) HomeSecondary(stringResource(R.string.gm_live_now, live), onLive, Modifier.onFocusChanged { lastFocused = it.isFocused })
    }
}

private val panel = RoundedCornerShape(10.dp)

/** "MEDAL TABLE · YOUR COUNTRY", "#31  Qatar  1 1 2". */
@Composable
private fun MedalTable(day: GamesDay) {
    val m = day.medals
    val said = stringResource(R.string.gm_medals, m.gold, m.silver, m.bronze)
    Column(
        Modifier.fillMaxWidth().background(ShashaColors.GamesCard, panel).border(0.5.dp, ShashaColors.GamesCardLine, panel)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(day.rank?.let { "#$it" }, day.country, said).joinToString(", ") }
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(stringResource(R.string.gm_table).uppercase(), color = ShashaColors.Gold, maxLines = 1,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.14.em))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            day.rank?.let { Text("#$it", color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp)) }
            Text(day.country, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Medal(m.gold, ShashaColors.GamesGoldChip, ShashaColors.Gold)
                Medal(m.silver, ShashaColors.GamesSilverChip, ShashaColors.GamesSilver)
                Medal(m.bronze, ShashaColors.GamesBronzeChip, ShashaColors.GamesBronze)
            }
        }
    }
}

@Composable
private fun Medal(n: Int, bg: Color, fg: Color) {
    Text(n.toString(), color = fg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp),
        modifier = Modifier.background(bg, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 3.dp))
}

/** "YOUR SPORTS TODAY": time (NOW when live), "Athletics · High jump final", and a badge: the country, FINAL or LIVE. */
@Composable
private fun Today(day: GamesDay, nowMs: Long, time: (Long) -> String) {
    val list = GamesPlan.schedule(day, nowMs)
    if (list.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().background(ShashaColors.GamesCard, panel).border(0.5.dp, ShashaColors.GamesCardLine, panel).padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.gm_today).uppercase(), color = ShashaColors.Games, maxLines = 1,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.14.em))
        list.forEach { e ->
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(if (e.live) stringResource(R.string.gm_now) else time(e.startMs), color = ShashaColors.TextPrimary, maxLines = 1, modifier = Modifier.width(30.dp),
                    style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp))
                Text("${e.sport} · ${e.detail}", color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
                val (label, bg, fg) = when {
                    e.live -> Triple(stringResource(R.string.gm_live), ShashaColors.GamesLive, ShashaColors.GamesChipText)
                    e.yours -> Triple(day.country.uppercase(), ShashaColors.Games, ShashaColors.GamesChipText)
                    else -> Triple(stringResource(R.string.gm_final), ShashaColors.GamesBadge, ShashaColors.GamesSilver)
                }
                Text(label, color = fg, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.sp),
                    modifier = Modifier.background(bg, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.5.dp))
            }
        }
    }
}

/** The design's four ribbons (1100×700 px at 860,-40), in the Games' colours. */
private val RIBBONS = listOf(
    "M40 520C240 300 480 240 760 300S1060 420 1100 380" to (ShashaColors.GamesRingBlue to .55f),
    "M0 600C260 380 520 330 790 390S1060 500 1100 470" to (ShashaColors.GamesRingGold to .55f),
    "M80 680C320 470 560 420 820 470S1060 580 1100 560" to (ShashaColors.GamesRingGreen to .45f),
    "M120 440C330 230 560 170 800 220S1040 330 1100 300" to (ShashaColors.GamesRingRed to .4f),
).map { (d, c) -> PathParser().parsePathString(d).toPath() to c }

/** The Games backdrop: a dawn sky (navy to teal to olive), a warm glow top right, the ribbons, faded under the text. */
@Composable
fun GamesScene(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val sx = size.width / 1920f
        val sy = size.height / 1080f
        drawRect(Brush.linearGradient(0f to ShashaColors.GamesSky0, .4f to ShashaColors.GamesSky1, .7f to ShashaColors.GamesSky2, 1f to ShashaColors.Bg,
            start = Offset(0f, 0f), end = Offset(size.width * .7f, size.height * 1.2f)))
        val c = Offset((980 + 600) * sx, (-320 + 500) * sy)
        drawCircle(Brush.radialGradient(0f to ShashaColors.GamesGlow, .55f to ShashaColors.GamesGlowSoft, 1f to Color.Transparent, center = c, radius = 600 * sx), 600 * sx, c)
        translate(860 * sx, -40 * sy) {
            scale(sx, sx, Offset.Zero) {
                RIBBONS.forEach { (p, c) -> drawPath(p, c.first.copy(alpha = c.second * .85f), style = Stroke(22f, cap = StrokeCap.Round)) }
            }
        }
        drawRect(Brush.verticalGradient(0f to Color.Transparent, .45f to ShashaColors.GamesShadeSoft, .62f to ShashaColors.GamesShadeFloor, 1f to ShashaColors.Bg))
        drawRect(Brush.horizontalGradient(0f to ShashaColors.GamesShade, .55f to ShashaColors.GamesShadeSoft.copy(alpha = .2f), 1f to Color.Transparent, endX = size.width))
    }
}
