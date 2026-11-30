package app.shasha.tv.ui.screens.pin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.delay

/** Posters of the blurred wall behind the dialog (PinLock.dc.html ghost grid, 6 × 3). */
private val GhostWall = listOf(
    R.drawable.poster_dunes, R.drawable.poster_city, R.drawable.poster_space_b, R.drawable.poster_ocean, R.drawable.poster_forest, R.drawable.poster_neon,
    R.drawable.poster_space, R.drawable.poster_stadium, R.drawable.poster_alps, R.drawable.poster_aurora, R.drawable.poster_canyon, R.drawable.poster_rain,
    R.drawable.poster_dunes_b, R.drawable.poster_city_b, R.drawable.poster_ocean_b, R.drawable.poster_snow, R.drawable.poster_alps_b, R.drawable.poster_aurora_b,
)

private val Keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "C", "0", "<")

/**
 * 02-04 PIN lock, also used to choose a PIN. Number keys on the remote type digits; OK on the pad does
 * the same with the D-pad. Back cancels. Focus starts on 5 (as drawn), or on Continue once unlocked.
 */
@Composable
fun PinScreen(
    ui: PinUi,
    onDigit: (Int) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    onLockAgain: () -> Unit,
) {
    val res = LocalResources.current
    val five = remember { FocusRequester() }
    val cont = remember { FocusRequester() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val waitLeft = ((ui.coolUntilMs - now + 999) / 1000).toInt()
    LaunchedEffect(ui.coolUntilMs) {
        while (ui.coolUntilMs > System.currentTimeMillis()) {
            now = System.currentTimeMillis(); delay(250)
        }
        now = System.currentTimeMillis()
    }

    val (title, sub) = when (val m = ui.mode) {
        is PinMode.Unlock -> if (ui.unlocked) stringResource(R.string.pin_unlocked) to stringResource(R.string.pin_welcome, m.profile.name)
            else stringResource(R.string.pin_enter) to stringResource(R.string.pin_protected, m.profile.name)
        is PinMode.Edit -> stringResource(R.string.pin_enter) to stringResource(R.string.pin_protected_edit, m.profile.name)
        is PinMode.Owner -> stringResource(R.string.pin_enter) to stringResource(R.string.pin_owner_needed)
        is PinMode.Choose -> if (m.first == null) stringResource(R.string.pin_choose) to stringResource(if (m.mismatch) R.string.pin_mismatch else R.string.pin_choose_sub, m.name)
            else stringResource(R.string.pin_confirm) to stringResource(R.string.pin_confirm_sub)
    }
    val alert = when {
        waitLeft > 0 -> pluralStringResource(R.plurals.pin_wait, waitLeft, waitLeft)
        ui.wrongTriesLeft != null -> pluralStringResource(R.plurals.pin_wrong, ui.wrongTriesLeft, ui.wrongTriesLeft)
        else -> null
    }
    val mismatch = (ui.mode as? PinMode.Choose)?.mismatch == true

    Box(Modifier.fillMaxSize().background(ShashaColors.PinBg), contentAlignment = Alignment.Center) {
        // Blurred poster wall (decorative).
        Column(Modifier.fillMaxSize().padding(40.dp).alpha(.22f).blur(1.5.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GhostWall.chunked(6).forEach { row ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { art ->
                        Image(painterResource(art), null, Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                    }
                }
            }
        }

        Column(
            Modifier
                .width(320.dp)
                .background(ShashaColors.PinDialog, RoundedCornerShape(15.dp))
                .border(0.5.dp, ShashaColors.White7, RoundedCornerShape(15.dp))
                .padding(24.dp)
                .semantics { paneTitle = title }
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Box(Modifier.size(42.dp).background(if (ui.unlocked) ShashaColors.Success else ShashaColors.PinIcon, CircleShape), contentAlignment = Alignment.Center) {
                Image(
                    painterResource(if (ui.unlocked) R.drawable.ic_lock_open else R.drawable.ic_lock), null, Modifier.size(20.dp),
                    colorFilter = ColorFilter.tint(if (ui.unlocked) ShashaColors.Bg else ShashaColors.TextPrimary),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp))
                Text(
                    sub, color = if (mismatch) ShashaColors.Warning else ShashaColors.ProfileNameIdle, textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp),
                )
            }
            if (!ui.unlocked) {
                Row(
                    Modifier.semantics { contentDescription = res.getString(R.string.pin_digits, ui.entered.length) },
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    repeat(4) { i ->
                        val on = i < ui.entered.length
                        Box(Modifier.size(13.dp).border(1.5.dp, if (on) ShashaColors.Accent else ShashaColors.SwitchOff, CircleShape).background(if (on) ShashaColors.Accent else ShashaColors.PinBg.copy(alpha = 0f), CircleShape))
                    }
                }
                alert?.let {
                    Text(
                        it, color = ShashaColors.Warning, textAlign = TextAlign.Center,
                        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Column(Modifier.width(200.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Keys.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { k ->
                                PadKey(
                                    k,
                                    onClick = {
                                        when (k) {
                                            "C" -> onClear()
                                            "<" -> onDelete()
                                            else -> onDigit(k.toInt())
                                        }
                                    },
                                    modifier = Modifier.weight(1f).then(if (k == "5") Modifier.focusRequester(five) else Modifier),
                                )
                            }
                        }
                    }
                }
                if (ui.mode is PinMode.Unlock || ui.mode is PinMode.Edit) {
                    Text(
                        stringResource(R.string.pin_forgot), color = ShashaColors.TextFaint, textAlign = TextAlign.Center,
                        style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp),
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShashaButton(
                        stringResource(R.string.pin_continue), onContinue, Modifier.focusRequester(cont), kind = ButtonKind.Primary,
                        padding = PaddingValues(horizontal = 18.dp, vertical = 8.dp), fontSize = 9.5f, radius = 6.dp,
                    )
                    ShashaButton(
                        stringResource(R.string.pin_lock_again), onLockAgain,
                        padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), fontSize = 9.5f, radius = 6.dp,
                    )
                }
                Text(stringResource(R.string.pin_stays), color = ShashaColors.TextFaint, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
            }
        }
    }

    RemoteActions(onAction = { a ->
        if (a is RemoteAction.Digit && !ui.unlocked) { onDigit(a.value); true } else false
    })
    BackHandler(onBack = onBack)
    LaunchedEffect(ui.unlocked, ui.mode) {
        runCatching { if (ui.unlocked) cont.requestFocus() else five.requestFocus() }
    }
}

@Composable
private fun PadKey(key: String, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val label = when (key) {
        "C" -> stringResource(R.string.pin_clear)
        "<" -> stringResource(R.string.pin_delete)
        else -> key
    }
    Box(
        modifier
            .height(38.dp)
            .focusRing(interaction, 8.dp)
            .background(if (focused) ShashaColors.PinKeyFocused else ShashaColors.PinKey, RoundedCornerShape(8.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        when (key) {
            "<" -> Image(painterResource(R.drawable.ic_backspace), null, Modifier.size(15.dp), colorFilter = ColorFilter.tint(ShashaColors.TextPrimary))
            "C" -> Text(label, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
            else -> Text(key, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp))
        }
    }
}
