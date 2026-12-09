package app.shasha.tv.ui.screens.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.VodArt
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors

/* The rest of the Home-Full strip: On tonight, Jump to a channel, Spotlight, Watch again, Keep exploring. Design px ÷ 2. */

/** On tonight's day chips. */
enum class TonightDay(val label: Int) { ALL(R.string.home_day_all), NOW(R.string.home_day_now), TONIGHT(R.string.home_day_tonight), TOMORROW(R.string.home_day_tomorrow) }

/** Which guide entries a day chip shows; [midnightMs] is the end of today. */
fun List<GuideItem>.forDay(day: TonightDay, nowMs: Long, midnightMs: Long): List<GuideItem> = when (day) {
    TonightDay.NOW -> filter { it.onAt(nowMs) }
    TonightDay.TONIGHT -> filter { it.startMs > nowMs && it.startMs < midnightMs }
    TonightDay.TOMORROW -> filter { it.startMs >= midnightMs }
    TonightDay.ALL -> this
}.take(20)

/** A pill chip (On tonight's days, Keep exploring): white when selected, glass otherwise; the focus ring shows where you are. */
@Composable
fun HomeChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, big: Boolean = false, live: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier.focusRing(interaction, 999.dp, scale = 1.05f).clip(RoundedCornerShape(999.dp))
            .background(if (selected) ShashaColors.ButtonPrimaryBg else ShashaColors.White13)
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = if (big) 12.dp else 9.dp, vertical = if (big) 6.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (live) PulseDot(4.dp)
        Text(text, color = if (selected) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary, maxLines = 1,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, fontSize = if (big) 9.sp else 8.sp))
    }
}

/** On tonight card (190×107): art, LIVE or start time top-left, title and channel bottom-left. */
@Composable
fun GuideCard(item: GuideItem, nowMs: Long, midnightMs: Long, time: (Long) -> String, onClick: () -> Unit, onFocused: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val live = item.onAt(nowMs)
    val badge = when {
        live -> stringResource(R.string.home_badge_live)
        item.startMs >= midnightMs -> stringResource(R.string.home_badge_tomorrow, time(item.startMs))
        else -> time(item.startMs)
    }
    Box(
        Modifier.size(190.dp, 107.dp).focusRing(interaction, 8.dp, scale = 1.04f).clip(RoundedCornerShape(8.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOf(item.title, item.channel.name, badge).joinToString(", ") },
    ) {
        VodArt(item.image, item.channel.key + item.startMs, poster = false, 190.dp, 107.dp, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to ShashaColors.CardScrim)))
        Text(badge, color = if (live) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary, maxLines = 1,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp),
            modifier = Modifier.padding(start = 7.dp, top = 7.dp).background(if (live) ShashaColors.Live else ShashaColors.Glass88, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ChannelLogo(item.channel, 16.dp, 3.dp, 5.sp)
            Column(Modifier.weight(1f)) {
                Text(item.title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp).merge(byContent()))
                Text(item.channel.name, color = ShashaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
            }
        }
    }
}

/**
 * Your channels (Home-Full's round logos): the logo on a round plate (68 dp), the clean name, and what's on
 * when the guide knows; one press tunes in.
 */
@Composable
fun ChannelTile(item: ChannelNow, onClick: () -> Unit, onFocused: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val channel = item.channel
    Column(Modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            Modifier.size(68.dp).focusRing(interaction, 34.dp, scale = 1.08f).clip(CircleShape).border(0.5.dp, ShashaColors.White14, CircleShape)
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = listOfNotNull(channel.name, item.now?.title).joinToString(", ") },
        ) { ChannelLogo(channel, 68.dp, 34.dp, 16.sp, inset = 13.dp) }
        Text(channel.name, color = if (focused) ShashaColors.TextPrimary else ShashaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp).merge(byContent()), modifier = Modifier.padding(top = 3.dp))
        item.now?.let { n ->
            Text(n.title, color = ShashaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp).merge(byContent()))
        }
    }
}

/** Watch again (190×107): art, "✓ Watched" top-left, title and kind bottom-left, source bottom-right. */
@Composable
fun WatchAgainCard(item: WatchedItem, sub: String, source: String, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val watched = stringResource(R.string.home_badge_watched)
    Box(
        modifier.size(190.dp, 107.dp).focusRing(interaction, 8.dp, scale = 1.04f).clip(RoundedCornerShape(8.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOf(item.title, sub, watched).joinToString(", ") },
    ) {
        VodArt(item.image, item.ref.key, poster = false, 190.dp, 107.dp, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to ShashaColors.CardScrim)))
        Text("✓ $watched", color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp),
            modifier = Modifier.padding(start = 7.dp, top = 7.dp).background(ShashaColors.Glass88, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 9.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Column(Modifier.weight(1f)) {
                Text(item.title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp).merge(byContent()))
                Text(sub, color = ShashaColors.TextSecondary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
            }
            if (source.isNotEmpty()) Text(source, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
    }
}

/**
 * Spotlight (824×200, Home-Full): backdrop under a left-to-right scrim, kicker, 32 sp title, synopsis,
 * Play and Add to My list. The poster pair on the board needs two titles; one backdrop carries it here.
 */
@Composable
fun SpotlightBanner(s: Spotlight, meta: String, inList: Boolean, onPlay: () -> Unit, onList: () -> Unit, onFocused: () -> Unit, playFocus: FocusRequester = remember { FocusRequester() }) {
    val m = s.item
    Box(Modifier.padding(end = 48.dp).size(824.dp, 200.dp).clip(RoundedCornerShape(11.dp))) {
        if (m.backdrop != null) VodArt(m.backdrop, m.ref.key, poster = false, 824.dp, 200.dp, Modifier.fillMaxSize())
        else Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to ShashaColors.Bg, 1f to ShashaColors.Stremio.copy(alpha = 0.28f))))
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to ShashaColors.Bg.copy(alpha = 0.94f), 0.42f to ShashaColors.Bg.copy(alpha = 0.7f), 0.75f to Color.Transparent)))
        // The board's tilted poster on the right: the title's own poster.
        if (m.poster != null) Box(Modifier.align(Alignment.CenterEnd).padding(end = 56.dp).graphicsLayer { rotationZ = 4f }.size(104.dp, 156.dp).clip(RoundedCornerShape(7.dp))) {
            VodArt(m.poster, m.ref.key, poster = true, 104.dp, 156.dp, Modifier.fillMaxSize())
        }
        Column(Modifier.padding(start = 28.dp, top = 26.dp).width(380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.home_spotlight_kicker), color = ShashaColors.Stremio, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.12.em))
            Text(m.title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = (-0.03).em).merge(byContent()))
            val body = listOfNotNull(meta.ifEmpty { null }, s.plot).joinToString(" — ")
            if (body.isNotEmpty()) Text(body, color = ShashaColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.5.sp, lineHeight = 15.sp))
            Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                HomePlay(stringResource(R.string.vod_play), onPlay, Modifier.focusRequester(playFocus).onFocusChanged { if (it.isFocused) onFocused() })
                HomeSecondary(stringResource(if (inList) R.string.vod_remove_from_list else R.string.vod_add_to_list), onList, Modifier.onFocusChanged { if (it.isFocused) onFocused() })
            }
        }
    }
}

/** End of Home: Keep exploring, with a chip per place to go and Back to top. */
@Composable
fun KeepExploring(onNav: (RailDest) -> Unit, onTop: () -> Unit) {
    // 32 dp on top: the Top 10 row's big outlined numbers reach below its posters.
    Column(Modifier.fillMaxWidth().padding(top = 32.dp, end = 48.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(stringResource(R.string.home_keep_exploring), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp))
        Text(stringResource(R.string.home_keep_exploring_line), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HomeChip(stringResource(R.string.home_go_discover), false, { onNav(RailDest.Discover) }, big = true)
            HomeChip(stringResource(R.string.home_go_movies), false, { onNav(RailDest.Movies) }, big = true)
            HomeChip(stringResource(R.string.home_go_series), false, { onNav(RailDest.Series) }, big = true)
            HomeChip(stringResource(R.string.home_go_guide), false, { onNav(RailDest.Guide) }, big = true)
            HomeChip(stringResource(R.string.home_back_to_top), false, onTop, big = true)
        }
    }
}
