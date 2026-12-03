package app.shasha.tv.ui.screens.vodplayer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.model.Quality
import app.shasha.core.service.WatchRules
import app.shasha.tv.R
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.TitleRef
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.VodArt
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.vod.ProgressLine
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.delay

/** 06-02 Up next: the credits keep playing small on the left, the next episode counts down on the right. */
@Composable
internal fun BoxScope.UpNextOverlay(
    vm: VodPlayerViewModel,
    state: VodUiState,
    upNext: UpNextState,
    position: VodPositionInfo,
    onAllEpisodes: () -> Unit,
    onOpen: (TitleRef) -> Unit,
) {
    val first = remember { FocusRequester() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(upNext.counting, upNext.startedAtMs) {
        while (upNext.counting) { now = System.currentTimeMillis(); delay(100) }
    }
    LaunchedEffect(upNext.counting) { delay(16); runCatching { first.requestFocus() } }
    val total = WatchRules.UP_NEXT_COUNTDOWN_MS
    val left = (total - (now - upNext.startedAtMs)).coerceIn(0, total)
    val pad = PaddingValues(vertical = 8.dp)

    // Credits label on the small video.
    val remaining = (position.durationMs - position.positionMs).coerceAtLeast(0)
    Text(
        stringResource(R.string.vod_credits_left, clockTime(remaining)),
        color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp),
        modifier = Modifier.padding(start = 58.dp, top = 49.dp).background(ShashaColors.UpNextBg, RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 2.5.dp),
    )
    // Progress along the bottom edge of the small video.
    ProgressLine(
        WatchRules.share(position.positionMs, position.durationMs),
        Modifier.padding(start = 50.dp, top = 318.dp).width(496.dp), rounded = true,
    )
    Column(Modifier.padding(start = 48.dp, top = 340.dp).width(500.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.vod_just_watched), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
        val e = state.episode
        Text(
            listOfNotNull(vm.title, e?.let { stringResource(R.string.vod_episode_code, it.season, it.episode) }, e?.title).joinToString(" · "),
            color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
        )
    }
    Column(Modifier.align(Alignment.TopEnd).padding(end = 48.dp, top = 40.dp).width(310.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        val next = upNext.next
        if (upNext.counting) {
            Column(
                Modifier.background(ShashaColors.UpNextCard, RoundedCornerShape(11.dp)).padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.vod_up_next), color = ShashaColors.Accent, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = 0.9.sp))
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
                    VodArt(next.thumbnail ?: state.details?.backdrop, vm.titleRef.key + next.itemSuffix, poster = false, 280.dp, 158.dp, Modifier.fillMaxSize())
                    CountdownRing(left, total)
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        stringResource(R.string.vod_episode_code, next.season, next.episode) + (next.title?.let { " · $it" } ?: ""),
                        color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                    )
                    val playback by vm.playback.collectAsStateWithLifecycle()
                    val source = playback.current?.let { a ->
                        // Isolated so an Arabic addon name can't reorder the quality next to it.
                        listOfNotNull("\u2068${a.sourceName}\u2069", a.candidate.quality.takeIf { it != Quality.UNKNOWN }?.label).joinToString(" ")
                    }
                    val meta = listOfNotNull(
                        next.durationSec?.takeIf { it > 0 }?.let { stringResource(R.string.vod_minutes, (it + 59) / 60) },
                        source?.let { stringResource(R.string.vod_same_source, it) },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) Text(meta, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShashaButton(stringResource(R.string.vod_play_now), { vm.playNext() }, Modifier.weight(1f).focusRequester(first), kind = ButtonKind.Primary, padding = pad, fontSize = 9.5f, radius = 6.dp)
                    ShashaButton(stringResource(R.string.vod_cancel), { vm.cancelUpNext() }, Modifier.weight(1f), padding = pad, fontSize = 9.5f, radius = 6.dp)
                }
            }
        } else {
            Column(
                Modifier.background(ShashaColors.UpNextCard, RoundedCornerShape(11.dp)).padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.vod_autoplay_stopped), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp))
                Text(stringResource(R.string.vod_autoplay_stopped_body), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp, lineHeight = 12.sp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShashaButton(stringResource(R.string.vod_all_episodes), onAllEpisodes, Modifier.weight(1f).focusRequester(first), kind = ButtonKind.Primary, padding = pad, fontSize = 9f, radius = 6.dp)
                    ShashaButton(stringResource(R.string.vod_next_episode), { vm.playNext() }, Modifier.weight(1f), padding = pad, fontSize = 9f, radius = 6.dp)
                }
            }
        }
        if (upNext.more.isNotEmpty()) {
            Text(stringResource(R.string.vod_more_like_this), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                for (m in upNext.more.take(3)) MorePoster(m, Modifier.weight(1f)) { onOpen(m.ref) }
            }
        }
    }
    ShashaButton(
        stringResource(R.string.vod_watch_credits), { vm.watchCredits() },
        Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 30.dp),
        padding = PaddingValues(horizontal = 13.dp, vertical = 7.dp), fontSize = 9f, radius = 6.dp,
    )
}

@Composable
private fun CountdownRing(leftMs: Long, totalMs: Long) {
    val track = ShashaColors.TextFaint
    val accent = ShashaColors.Accent
    Box(Modifier.size(70.dp).background(ShashaColors.CountdownBg, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(62.dp)) {
            val stroke = 3.dp.toPx()
            val inset = stroke / 2
            val arc = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
            drawArc(accent, -90f, 360f * leftMs / totalMs.toFloat(), false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Text(((leftMs + 999) / 1000).toString(), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp))
    }
}

@Composable
private fun MorePoster(m: LibraryItem, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.aspectRatio(2f / 3f).focusRing(interaction, 6.dp).clip(RoundedCornerShape(6.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = m.title },
        contentAlignment = Alignment.BottomStart,
    ) {
        VodArt(m.poster, m.ref.key, poster = true, 96.dp, 144.dp, Modifier.fillMaxSize())
        Box(Modifier.fillMaxWidth().height(40.dp).background(ShashaColors.PosterScrim))
        Text(m.title, color = ShashaColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp), modifier = Modifier.padding(6.dp))
    }
}
