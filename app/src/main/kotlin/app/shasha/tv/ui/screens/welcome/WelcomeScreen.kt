package app.shasha.tv.ui.screens.welcome

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.cast.PhoneAction
import app.shasha.core.cast.PhoneActions
import app.shasha.core.cast.PhoneEvent
import app.shasha.core.cast.PhoneForm
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.PhoneMirror
import app.shasha.tv.ui.components.PhoneQrCode
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.phonePairingCode
import app.shasha.tv.ui.screens.onboarding.ObStep
import app.shasha.tv.ui.screens.onboarding.obStepLabels
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors

/**
 * 01-01 Welcome (first run). Design: design/source/Welcome.dc.html, px ÷ 2.
 * Get started opens onboarding. Restore reports "not ready". The phone panel's QR pairs a phone (CastServer),
 * which then shows each setup step's form (PhoneMirror).
 */
@Composable
fun WelcomeScreen(onGetStarted: () -> Unit, onNotReady: () -> Unit) {
    var phonePanel by rememberSaveable { mutableStateOf(true) }
    val getStarted = remember { FocusRequester() }

    Box(Modifier.fillMaxSize().background(ShashaColors.Bg)) {
        Image(
            painter = painterResource(R.drawable.backdrop_aurora),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // linear-gradient(90deg, rgba(5,7,10,.9) 0%, .55 55%, .35 100%)
        Box(
            Modifier.fillMaxSize().background(
                // Darkest on the start side, so it follows the text in RTL.
                if (LocalLayoutDirection.current == LayoutDirection.Rtl) Brush.horizontalGradient(
                    0f to ShashaColors.Bg.copy(alpha = .35f),
                    .45f to ShashaColors.Bg.copy(alpha = .55f),
                    1f to ShashaColors.Bg.copy(alpha = .9f),
                ) else Brush.horizontalGradient(
                    0f to ShashaColors.Bg.copy(alpha = .9f),
                    .55f to ShashaColors.Bg.copy(alpha = .55f),
                    1f to ShashaColors.Bg.copy(alpha = .35f),
                ),
            ),
        )

        Column(
            modifier = Modifier.padding(start = 80.dp, top = 75.dp).width(450.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Box(
                Modifier.size(60.dp).background(ShashaColors.Accent, RoundedCornerShape(17.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(painterResource(R.drawable.shasha_mark_on_accent), contentDescription = null, modifier = Modifier.size(46.5.dp))
            }
            Text(
                stringResource(R.string.welcome_kicker),
                color = ShashaColors.Accent,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.sp, letterSpacing = .16.em),
            )
            Text(
                stringResource(R.string.welcome_title),
                color = ShashaColors.TextPrimary,
                // CSS line-height .98 lets the glyphs overflow the line box (negative half-leading);
                // Compose keeps them inside. Pull the block up 20 px and in 12 px to match 01-01.
                modifier = Modifier.layout { measurable, constraints ->
                    val p = measurable.measure(constraints)
                    val top = 10.dp.roundToPx()
                    val bottom = 6.dp.roundToPx()
                    layout(p.width, (p.height - top - bottom).coerceAtLeast(0)) { p.place(0, -top) }
                },
                style = TextStyle(
                    fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 48.sp,
                    lineHeight = 47.sp, letterSpacing = (-0.02).em,
                ),
            )
            Text(
                stringResource(R.string.welcome_body),
                color = ShashaColors.TextBody,
                modifier = Modifier.widthIn(max = 380.dp),
                style = TextStyle(fontFamily = BodyFamily, fontSize = 11.5.sp, lineHeight = 17.25.sp),
            )
            Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShashaButton(
                    text = stringResource(R.string.welcome_get_started),
                    onClick = onGetStarted,
                    kind = ButtonKind.Primary,
                    padding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    fontSize = 11f,
                    modifier = Modifier.focusRequester(getStarted),
                    trailing = { tint ->
                        Image(
                            painterResource(R.drawable.ic_chevron_right), contentDescription = null,
                            colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(10.dp),
                        )
                    },
                )
                ShashaButton(stringResource(R.string.welcome_phone), onClick = { phonePanel = !phonePanel })
                ShashaButton(stringResource(R.string.welcome_restore), onClick = onNotReady)
            }
        }

        if (phonePanel) PhonePanel(Modifier.align(Alignment.TopEnd).padding(top = 110.dp, end = 80.dp))

        Text(
            stringResource(R.string.welcome_language_hint),
            color = ShashaColors.TextSecondary,
            style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 28.dp, end = 80.dp)
                .background(ShashaColors.ChipDark, RoundedCornerShape(5.dp))
                .padding(horizontal = 7.dp, vertical = 4.5.dp),
        )

        Row(
            Modifier.align(Alignment.BottomStart).padding(start = 80.dp, end = 80.dp, bottom = 32.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            FeatureTile(R.drawable.ic_live_tv, ShashaColors.Live, R.string.tile_live_title, R.string.tile_live_sub, Modifier.weight(1f))
            FeatureTile(R.drawable.ic_movies_series, ShashaColors.Accent, R.string.tile_vod_title, R.string.tile_vod_sub, Modifier.weight(1f))
            FeatureTile(R.drawable.ic_discover, ShashaColors.Stremio, R.string.tile_stremio_title, R.string.tile_stremio_sub, Modifier.weight(1f))
            FeatureTile(R.drawable.ic_cast, ShashaColors.Success, R.string.tile_cast_title, R.string.tile_cast_sub, Modifier.weight(1f))
        }
    }

    LaunchedEffect(Unit) { getStarted.requestFocus() }

    // "Set up from my phone": the phone shows the same welcome and starts setup from there.
    PhoneMirror(
        PhoneForm(
            screen = "welcome",
            kicker = stringResource(R.string.welcome_kicker),
            title = stringResource(R.string.welcome_title).replace('\n', ' '),
            body = stringResource(R.string.welcome_body),
            stepLabels = obStepLabels(upTo = ObStep.PREFERENCES),
            actions = listOf(PhoneAction(PhoneActions.NEXT, stringResource(R.string.welcome_get_started), primary = true)),
        ),
    ) { e -> if (e is PhoneEvent.Action && e.id == PhoneActions.NEXT) onGetStarted() }
}

@Composable
private fun PhonePanel(modifier: Modifier) {
    Column(
        modifier = modifier
            .width(230.dp)
            .background(ShashaColors.Glass88, RoundedCornerShape(13.dp))
            .border(0.5.dp, ShashaColors.GlassBorderStrong, RoundedCornerShape(13.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Text(
            stringResource(R.string.welcome_phone_kicker),
            color = ShashaColors.Cast,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = .12.em),
        )
        PhoneQrCode(120.dp)
        Text(
            stringResource(R.string.welcome_phone_body),
            color = ShashaColors.TextBody,
            style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp, lineHeight = 13.5.sp),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.welcome_phone_code), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
            Text(
                "[${phonePairingCode()}]",
                color = ShashaColors.Accent,
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = .2.em),
            )
        }
    }
}

@Composable
private fun FeatureTile(@DrawableRes icon: Int, tint: Color, @StringRes title: Int, @StringRes sub: Int, modifier: Modifier) {
    Row(
        modifier = modifier
            .background(ShashaColors.Glass70, RoundedCornerShape(9.dp))
            .border(0.5.dp, ShashaColors.GlassBorder, RoundedCornerShape(9.dp))
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(24.dp).background(ShashaColors.IconTile, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            Image(painterResource(icon), contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(12.dp))
        }
        Column {
            Text(stringResource(title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
            Spacer(Modifier.height(1.5.dp))
            Text(stringResource(sub), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
    }
}
