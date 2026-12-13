package app.shasha.tv.ui.screens.onboarding

import app.shasha.core.cast.PhoneAction
import app.shasha.core.cast.PhoneActions
import app.shasha.core.cast.PhoneEvent
import app.shasha.core.cast.PhoneForm
import app.shasha.core.cast.PhoneStatus
import app.shasha.tv.ui.components.PhoneMirror
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.service.SyncJob
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.screens.sync.SyncStatusViewModel
import app.shasha.tv.ui.screens.sync.jobTitle
import app.shasha.tv.ui.screens.sync.jobUi
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaAnim
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaMotion
import java.text.NumberFormat

/** Progress ring (ObImport): 4 px track, accent arc. */
@Composable
fun ProgressRing(fraction: Float, size: Dp, modifier: Modifier = Modifier, stroke: Dp = 4.dp) {
    val reduce = LocalReduceMotion.current
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), ShashaAnim.fade(ShashaMotion.PanelMs, reduce), label = "ring")
    Canvas(modifier.size(size)) {
        val w = stroke.toPx()
        val arcSize = Size(this.size.width - w, this.size.height - w)
        drawArc(ShashaColors.White12, 0f, 360f, false, Offset(w / 2, w / 2), arcSize, style = Stroke(w))
        drawArc(ShashaColors.Accent, -90f, 360f * f, false, Offset(w / 2, w / 2), arcSize, style = Stroke(w, cap = StrokeCap.Round))
    }
}

private val BuildingJobs = listOf(SyncJob.LIVE, SyncJob.VOD, SyncJob.GUIDE, SyncJob.ADDONS, SyncJob.CHOICES, SyncJob.SPORTS, SyncJob.DEAD_CHECK)

/** 01-09 Building your TV. Continue works at once; the sync keeps running in the background. */
@Composable
fun BuildingStep(status: SyncStatusViewModel, onBack: () -> Unit, onNext: () -> Unit) {
    val snap by status.snapshot.collectAsStateWithLifecycle()
    val settings by status.settings.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val fraction = snap?.fraction ?: 0f
    val pct = (fraction * 100).toInt()

    ObScaffold(
        step = ObStep.BUILDING,
        kicker = stringResource(R.string.ob_build_kicker),
        title = stringResource(R.string.ob_build_title),
        body = stringResource(R.string.ob_build_body),
        onBack = onBack,
        primaryLabel = stringResource(R.string.ob_continue),
        onPrimary = onNext,
        primaryFocus = focus,
        phone = ObPhoneSpec(
            status = PhoneStatus(
                "$pct% · " + stringResource(if (snap?.finished == true || pct >= 85) R.string.ob_build_ready else R.string.ob_build_eta),
                if (snap?.finished == true) PhoneStatus.OK else PhoneStatus.BUSY,
            ),
        ),
        leftExtras = {
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                ProgressRing(fraction, 46.dp)
                Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("$pct%", color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp))
                    Text(
                        stringResource(if (snap?.finished == true) R.string.ob_build_ready else if (pct >= 85) R.string.ob_build_ready else R.string.ob_build_eta),
                        color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp),
                    )
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BuildingJobs.forEach { job ->
                val ui = jobUi(snap?.get(job), settings?.nightlyDeadCheck ?: true)
                Row(
                    Modifier.fillMaxWidth().background(ShashaColors.GlassList, RoundedCornerShape(8.dp)).border(0.5.dp, ShashaColors.White6, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Box(
                        Modifier.size(17.dp).background(if (ui.failed) ShashaColors.Warning else if (ui.done) ShashaColors.Success else if (ui.running) ShashaColors.Accent else ShashaColors.White14, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ui.done && !ui.failed) Image(painterResource(R.drawable.ic_check), null, Modifier.size(9.dp), colorFilter = ColorFilter.tint(ShashaColors.Bg))
                        if (ui.failed) Text("!", color = ShashaColors.Bg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.ExtraBold, fontSize = 8.sp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row {
                            Text(jobTitle(job), color = ShashaColors.TextPrimary, modifier = Modifier.weight(1f), style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
                            Text(ui.status, color = ui.color, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp))
                        }
                        Bar(ui.fill, ui.color)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Bar(fill: Float, color: Color, height: Dp = 2.5.dp, track: Color = ShashaColors.White12) {
    Box(Modifier.fillMaxWidth().height(height).background(track, RoundedCornerShape(height / 2))) {
        if (fill > 0f) Box(Modifier.fillMaxWidth(fill).height(height).background(color, RoundedCornerShape(height / 2)))
    }
}

/** 01-10 All set: summary chips, tips, Start watching (→ Who's watching) or the tour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoneStep(status: SyncStatusViewModel, onStart: () -> Unit, onTour: () -> Unit, onBack: () -> Unit) {
    val s by status.summary.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val nf = remember { NumberFormat.getIntegerInstance() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    PhoneMirror(
        PhoneForm(
            screen = "setup", step = ObStep.DONE.number, steps = ObStep.entries.size, stepLabel = stringResource(ObStep.DONE.label),
            stepLabels = obStepLabels(),
            title = stringResource(R.string.ob_done_title), body = stringResource(R.string.ob_done_body),
            actions = listOf(
                PhoneAction("tour", stringResource(R.string.ob_done_tour)),
                PhoneAction(PhoneActions.NEXT, stringResource(R.string.ob_done_start), primary = true),
            ),
        ),
    ) { e ->
        if (e is PhoneEvent.Action) when (e.id) { PhoneActions.NEXT -> onStart(); "tour" -> onTour() }
    }

    Box(Modifier.fillMaxSize().background(ShashaColors.Bg)) {
        Image(painterResource(ObStep.DONE.backdrop), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        val stops = arrayOf(0f to ShashaColors.DoneScrimStart, .6f to ShashaColors.DoneScrimMid, 1f to ShashaColors.DoneScrimEnd)
        Box(Modifier.fillMaxSize().background(if (rtl) Brush.horizontalGradient(*stops.map { (1f - it.first) to it.second }.reversed().toTypedArray()) else Brush.horizontalGradient(*stops)))
        ObSteps(ObStep.DONE, Modifier.padding(start = 80.dp, end = 80.dp, top = 55.dp))

        Column(Modifier.padding(start = 80.dp, top = 115.dp).width(490.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Box(Modifier.size(42.dp).background(ShashaColors.Success, CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_check), null, Modifier.size(22.dp), colorFilter = ColorFilter.tint(ShashaColors.Bg))
            }
            Text(
                stringResource(R.string.ob_done_title), color = ShashaColors.TextPrimary,
                // CSS line-height 1 lets glyphs overflow; trim the line box to match 01-10.
                modifier = Modifier.layout { m, c ->
                    val p = m.measure(c)
                    val top = 5.dp.roundToPx()
                    val bottom = 4.dp.roundToPx()
                    layout(p.width, (p.height - top - bottom).coerceAtLeast(0)) { p.place(0, -top) }
                },
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 40.sp))
            Text(stringResource(R.string.ob_done_body), color = ShashaColors.TextBody, modifier = Modifier.widthIn(max = 410.dp), style = TextStyle(fontFamily = BodyFamily, fontSize = 11.sp, lineHeight = 16.5.sp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SummaryChip(nf.format(s.sources), pluralStringResource(R.plurals.sum_sources, s.sources), ShashaColors.Accent)
                SummaryChip(nf.format(s.channels), pluralStringResource(R.plurals.sum_channels, s.channels), ShashaColors.Live)
                SummaryChip(nf.format(s.titles), stringResource(R.string.sum_titles), ShashaColors.Accent)
                SummaryChip(nf.format(s.addons), pluralStringResource(R.plurals.sum_addons, s.addons), ShashaColors.Stremio)
                SummaryChip(nf.format(s.profiles), pluralStringResource(R.plurals.sum_profiles, s.profiles), ShashaColors.TextPrimary)
                SummaryChip(nf.format(s.teams), pluralStringResource(R.plurals.sum_teams, s.teams), ShashaColors.Success)
            }
            Row(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShashaButton(
                    stringResource(R.string.ob_done_start), onStart, Modifier.focusRequester(focus), kind = ButtonKind.Primary,
                    padding = PaddingValues(horizontal = 20.dp, vertical = 10.dp), fontSize = 11f,
                    trailing = { tint -> Image(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(10.dp), colorFilter = ColorFilter.tint(tint)) },
                )
                ShashaButton(stringResource(R.string.ob_done_tour), onTour, padding = PaddingValues(horizontal = 15.dp, vertical = 10.dp), fontSize = 10f)
            }
        }

        Column(Modifier.align(Alignment.TopEnd).padding(top = 115.dp, end = 80.dp).width(260.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            ObSectionLabel(stringResource(R.string.ob_done_tips))
            Tip("◀", ShashaColors.White16, ShashaColors.TextPrimary, R.string.ob_tip_menu, R.string.ob_tip_menu_d)
            Tip(stringResource(R.string.ob_tip_key_mic), ShashaColors.White16, ShashaColors.TextPrimary, R.string.ob_tip_search, R.string.ob_tip_search_d)
            Tip(stringResource(R.string.key_hold_ok), ShashaColors.TextPrimary, ShashaColors.Bg, R.string.ob_tip_options, R.string.ob_tip_options_d)
            Tip("QR", ShashaColors.Cast, ShashaColors.Bg, R.string.ob_tip_phone, R.string.ob_tip_phone_d)
        }
    }
    BackHandler(onBack = onBack)
}

@Composable
private fun SummaryChip(n: String, label: String, dot: Color) {
    Row(
        Modifier.background(ShashaColors.Glass70, RoundedCornerShape(7.dp)).border(0.5.dp, ShashaColors.White10, RoundedCornerShape(7.dp)).padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(5.dp).background(dot, CircleShape))
        Text(n, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp))
        Text(label, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
    }
}

@Composable
private fun Tip(key: String, keyBg: Color, keyFg: Color, title: Int, sub: Int) {
    Row(
        Modifier.fillMaxWidth().background(ShashaColors.Glass78, RoundedCornerShape(8.dp)).border(0.5.dp, ShashaColors.GlassBorder, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.height(18.dp).widthIn(min = 22.dp).background(keyBg, RoundedCornerShape(9.dp)).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
            Text(key, color = keyFg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(stringResource(title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
            Text(stringResource(sub), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
    }
}

/** Spotlight rectangles of the four tips, design px ÷ 2 (ObTour.dc.html), and where the card sits. */
private data class TourTip(val title: Int, val body: Int, val spot: List<Float>, val card: Pair<Float, Float>)

private val TourTips = listOf(
    TourTip(R.string.tour_1_t, R.string.tour_1_s, listOf(2f, 15f, 44f, 510f), 75f to 60f),
    TourTip(R.string.tour_2_t, R.string.tour_2_s, listOf(84f, 228f, 215f, 42f), 330f to 190f),
    TourTip(R.string.tour_3_t, R.string.tour_3_s, listOf(84f, 300f, 876f, 143f), 610f to 75f),
    TourTip(R.string.tour_4_t, R.string.tour_4_s, listOf(84f, 446f, 876f, 94f), 610f to 165f),
)

/**
 * 01-11 Guided tour over Home, dimmed. Home is still the milestone-7 placeholder underneath, so the
 * spotlights mark where the rail, Resume, rows and live row will be.
 */
@Composable
fun TourOverlay(home: @Composable () -> Unit, onFinish: () -> Unit) {
    var i by rememberSaveable { mutableIntStateOf(0) }
    val tip = TourTips[i]
    val reduce = LocalReduceMotion.current
    val spec = ShashaAnim.slide<Dp>(300, reduce)
    val x by animateDpAsState(tip.spot[0].dp, spec, label = "x")
    val y by animateDpAsState(tip.spot[1].dp, spec, label = "y")
    val w by animateDpAsState(tip.spot[2].dp, spec, label = "w")
    val h by animateDpAsState(tip.spot[3].dp, spec, label = "h")
    val next = remember { FocusRequester() }
    LaunchedEffect(i) { runCatching { next.requestFocus() } }

    Box(Modifier.fillMaxSize()) {
        // Home underneath; focus stays on the tip card while the tour is open.
        Box(Modifier.fillMaxSize().focusProperties { canFocus = false }) { home() }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(ShashaColors.TourScrim)
            val r = 9.dp.toPx()
            val rtl = layoutDirection == LayoutDirection.Rtl
            val left = if (rtl) size.width - (x + w).toPx() else x.toPx()
            drawRoundRect(Color.Black, Offset(left, y.toPx()), Size(w.toPx(), h.toPx()), CornerRadius(r), blendMode = BlendMode.Clear)
            val o = 3.dp.toPx() + 0.75.dp.toPx()
            drawRoundRect(ShashaColors.Accent, Offset(left - o, y.toPx() - o), Size(w.toPx() + 2 * o, h.toPx() + 2 * o), CornerRadius(r + o), style = Stroke(1.5.dp.toPx()))
        }
        Column(
            Modifier.offset(tip.card.first.dp, tip.card.second.dp).width(260.dp)
                .focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
                .background(ShashaColors.TextPrimary, RoundedCornerShape(11.dp)).padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stringResource(R.string.tour_tip_of, i + 1, TourTips.size), color = ShashaColors.OnLightKicker, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = .12.em))
            Text(stringResource(tip.title), color = ShashaColors.Bg, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 17.sp))
            Text(stringResource(tip.body), color = ShashaColors.OnLightBody, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp, lineHeight = 13.5.sp))
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                TourTips.indices.forEach { j ->
                    Box(Modifier.size(if (j == i) 14.dp else 4.dp, 4.dp).background(if (j == i) ShashaColors.Bg else ShashaColors.TextMuted, RoundedCornerShape(2.dp)))
                }
                Spacer(Modifier.weight(1f))
                TourButton(stringResource(R.string.tour_skip), dark = false, onClick = onFinish)
                TourButton(
                    stringResource(if (i < TourTips.lastIndex) R.string.tour_next else R.string.tour_got_it), dark = true,
                    onClick = { if (i < TourTips.lastIndex) i++ else onFinish() }, modifier = Modifier.focusRequester(next),
                )
            }
        }
    }
    BackHandler { if (i > 0) i-- else onFinish() }
}

@Composable
private fun TourButton(text: String, dark: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ShashaButton(
        text, onClick, modifier,
        kind = if (dark) ButtonKind.Dark else ButtonKind.GhostOnLight,
        padding = PaddingValues(horizontal = if (dark) 12.dp else 8.dp, vertical = 6.dp), fontSize = if (dark) 8.5f else 8f, radius = 6.dp,
    )
}
