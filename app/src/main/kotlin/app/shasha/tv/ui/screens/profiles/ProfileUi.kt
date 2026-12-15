package app.shasha.tv.ui.screens.profiles

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.service.AgeLimit
import app.shasha.tv.R
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.StartScreen
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.ui.screens.onboarding.label
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.DisplayFamily
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date

/** "Kids channels" for the Kids group, "News channels" for News, "Channel group" when none is picked. */
@Composable
fun startLabel(profile: ProfileEntity): String = when (profile.start) {
    StartScreen.CHANNEL_GROUP, StartScreen.KIDS_CHANNELS ->
        profile.channelGroup?.let { stringResource(R.string.who_group_channels, it) } ?: stringResource(StartScreen.CHANNEL_GROUP.label())
    else -> stringResource(profile.start.label())
}

@StringRes
fun AgeLimit.label(): Int = when (this) {
    AgeLimit.ALL -> R.string.age_all
    AgeLimit.AGE_6 -> R.string.age_6
    AgeLimit.AGE_12 -> R.string.age_12
    AgeLimit.AGE_16 -> R.string.age_16
    AgeLimit.AGE_18 -> R.string.age_18
}

fun ProfileEntity.age(): AgeLimit = runCatching { AgeLimit.valueOf(ageLimit) }.getOrDefault(AgeLimit.AGE_12)

/** Start screens offered in Edit profile (02-03), in grid order: label icon, description, artwork. */
data class StartTile(val screen: StartScreen, @DrawableRes val icon: Int, @StringRes val desc: Int, @DrawableRes val art: Int)

val StartTiles = listOf(
    StartTile(StartScreen.HOME, R.drawable.ic_rail_home, R.string.pe_desc_home, R.drawable.backdrop_dunes),
    StartTile(StartScreen.LAST_CHANNEL, R.drawable.ic_rail_live, R.string.pe_desc_last, R.drawable.backdrop_rain),
    StartTile(StartScreen.SPORTS, R.drawable.ic_rail_sports, R.string.pe_desc_sports, R.drawable.backdrop_stadium),
    StartTile(StartScreen.CHANNEL_GROUP, R.drawable.ic_group, R.string.pe_desc_group, R.drawable.backdrop_canyon),
    StartTile(StartScreen.DISCOVER, R.drawable.ic_rail_discover, R.string.pe_desc_discover, R.drawable.backdrop_space),
    StartTile(StartScreen.TV_GUIDE, R.drawable.ic_rail_guide, R.string.pe_desc_guide, R.drawable.backdrop_city),
)

/** Logo tile + wordmark at the top of full-screen pages (02-02). */
@Composable
fun LogoLockup(modifier: Modifier = Modifier) {
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = "Shasha" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.foundation.layout.Box(Modifier.size(24.dp).background(ShashaColors.Accent, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.shasha_mark_on_accent), null, Modifier.size(18.5.dp))
        }
        Text("shasha", color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp))
    }
}

/** Current time, following the clock setting (12 h / 24 h / device). Updates every minute. */
@Composable
fun ClockText(format: ClockFormat, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    val h24 = when (format) {
        ClockFormat.H24 -> true
        ClockFormat.H12 -> false
        ClockFormat.AUTO -> android.text.format.DateFormat.is24HourFormat(context)
    }
    val text = SimpleDateFormat(if (h24) "HH:mm" else "h:mm a", LocalLocale.current.platformLocale).format(now)
    Text(text, color = ShashaColors.TextPrimary, modifier = modifier.padding(0.dp), style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp))
}
