package app.shasha.tv.ui.screens.vodplayer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MimeTypes
import androidx.tv.material3.Text
import app.shasha.core.service.SubtitleOrigin
import app.shasha.tv.R
import app.shasha.tv.platform.AppSettings
import app.shasha.tv.playback.TrackChoice
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import java.util.Locale

enum class TracksTab { Audio, Subtitles, Quality }

/** What the 05-03 Playback options sheet works on: the movie/series player or the live player. */
interface TracksHost {
    val maxHeight: kotlinx.coroutines.flow.StateFlow<Int?>
    /** "Search more subtitles…" (subtitle addons; movies and series only). */
    val canSearchSubtitles: Boolean get() = false
    /** Manual sync (addon subtitle files; movies and series only). */
    val canSyncSubtitles: Boolean get() = false
    /** The note under Audio and Subtitles, and under Quality. */
    val rememberNote: Int
    val qualityNote: Int
    fun audioTracks(): List<TrackChoice>
    fun selectAudio(t: TrackChoice)
    fun videoHeights(): List<Int>
    fun setQuality(height: Int?)
    fun selectSubtitle(id: String?, remember: Boolean = true)
    fun searchSubtitles() {}
    fun nudgeSync(deltaMs: Long) {}
    fun setSubtitleSize(i: Int)
    fun setSubtitleStyle(i: Int)
}

private data class Radio(val title: String, val detail: String, val on: Boolean, val onPick: () -> Unit)

/** 05-03 Playback options: Audio, Subtitles (with size, style, manual sync) and Quality. */
@Composable
fun BoxScope.TracksPanel(vm: TracksHost, tab: TracksTab, subs: SubState, settings: AppSettings?, onTab: (TracksTab) -> Unit, onClose: () -> Unit) {
    val firstOn = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    val maxHeight by vm.maxHeight.collectAsStateWithLifecycle()
    val rows: List<Radio> = when (tab) {
        TracksTab.Audio -> vm.audioTracks().map { t -> Radio(languageLabel(t), audioDetail(t), t.selected) { vm.selectAudio(t) } }
            .ifEmpty { listOf(Radio(stringResource(R.string.vod_audio_default), "", true) {}) }
        TracksTab.Subtitles -> {
            val off = Radio(stringResource(R.string.vod_subs_off), "", subs.selected == null) { vm.selectSubtitle(null) }
            val list = subs.options.map { o ->
                val origin = if (o.origin == SubtitleOrigin.EMBEDDED) stringResource(R.string.vod_subs_embedded) else stringResource(R.string.vod_subs_addon)
                Radio(o.label, origin, o.id == subs.selected) { vm.selectSubtitle(o.id) }
            }
            val search = if (!vm.canSearchSubtitles) null else Radio(
                stringResource(if (subs.searching) R.string.vod_subs_searching else R.string.vod_subs_search),
                stringResource(if (subs.searched) R.string.vod_subs_search_done else R.string.vod_subs_search_d),
                false,
            ) { vm.searchSubtitles() }
            listOf(off) + list + listOfNotNull(search)
        }
        TracksTab.Quality -> {
            val heights = vm.videoHeights()
            val steps = listOf(2160, 1080, 720, 480).filter { h -> heights.isEmpty() || heights.any { it >= h } || h == 480 }
            listOf(Radio(stringResource(R.string.vod_quality_auto), stringResource(R.string.vod_quality_auto_d), maxHeight == null) { vm.setQuality(null) }) +
                steps.map { h -> Radio(qualityName(h), qualityDetail(h), maxHeight == h) { vm.setQuality(h) } }
        }
    }
    Column(
        Modifier.align(Alignment.CenterEnd).width(320.dp).fillMaxHeight().background(ShashaColors.TracksPanel).padding(horizontal = 24.dp, vertical = 27.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.vod_options_title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp), modifier = Modifier.weight(1f))
            ShashaButton(stringResource(R.string.vod_done), onClose, kind = ButtonKind.Secondary, padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.5.dp), fontSize = 8f, radius = 5.dp)
        }
        Row(Modifier.fillMaxWidth().background(ShashaColors.TrackTabs, RoundedCornerShape(14.dp)).padding(2.5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (t in TracksTab.entries) {
                val label = stringResource(
                    when (t) { TracksTab.Audio -> R.string.vod_tab_audio; TracksTab.Subtitles -> R.string.vod_tab_subs; TracksTab.Quality -> R.string.vod_tab_quality },
                )
                TabPill(label, t == tab, Modifier.weight(1f)) { onTab(t) }
            }
        }
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(rows) { i, r ->
                RadioRow(r, Modifier.then(if (r.on || (rows.none { it.on } && i == 0)) Modifier.focusRequester(firstOn) else Modifier))
            }
        }
        if (tab == TracksTab.Subtitles) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(ShashaColors.TrackDivider))
            ChipLine(stringResource(R.string.vod_subs_size), listOf(R.string.vod_size_small, R.string.vod_size_medium, R.string.vod_size_large), settings?.subtitleSize ?: 1, vm::setSubtitleSize)
            ChipLine(stringResource(R.string.vod_subs_style), listOf(R.string.vod_style_outline, R.string.vod_style_box, R.string.vod_style_yellow), settings?.subtitleStyle ?: 0, vm::setSubtitleStyle)
            if (vm.canSyncSubtitles) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.vod_subs_sync), color = ShashaColors.TextPrimary, style = label(), modifier = Modifier.weight(1f))
                SmallButton("−", stringResource(R.string.vod_sync_earlier)) { vm.nudgeSync(-100) }
                Text(
                    (if (subs.offsetMs > 0) "+" else "") + String.format(Locale.ROOT, "%.1f s", subs.offsetMs / 1000f),
                    color = ShashaColors.TextPrimary, style = label(), modifier = Modifier.width(45.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                SmallButton("+", stringResource(R.string.vod_sync_later)) { vm.nudgeSync(100) }
            }
        }
        Spacer(Modifier.weight(0.01f))
        Text(
            stringResource(if (tab == TracksTab.Quality) vm.qualityNote else vm.rememberNote),
            color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp, lineHeight = 11.sp),
        )
    }
    LaunchedEffect(tab) { runCatching { firstOn.requestFocus() } }
}

private fun label() = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp)

@Composable
private fun TabPill(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.focusRing(interaction, 11.dp)
            .background(if (on) ShashaColors.ButtonPrimaryBg else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(11.dp))
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { selected = on }
            .padding(vertical = 5.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (on) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
    }
}

@Composable
private fun RadioRow(r: Radio, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth()
            .focusRing(interaction, 7.dp)
            .background(if (r.on) ShashaColors.TrackRowOn else ShashaColors.TrackRow, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.RadioButton, onClick = r.onPick)
            .semantics { selected = r.on; contentDescription = listOf(r.title, r.detail).filter { it.isNotEmpty() }.joinToString(", ") }
            .padding(horizontal = 10.dp, vertical = 7.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(Modifier.size(13.dp).border(1.5.dp, if (r.on) ShashaColors.Accent else ShashaColors.RadioOff, CircleShape), contentAlignment = Alignment.Center) {
            if (r.on) Box(Modifier.size(6.dp).background(ShashaColors.Accent, CircleShape))
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(r.title, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
            if (r.detail.isNotEmpty()) Text(r.detail, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
    }
}

@Composable
private fun ChipLine(title: String, labels: List<Int>, current: Int, onPick: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = ShashaColors.TextPrimary, style = label(), modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            labels.forEachIndexed { i, l ->
                val interaction = remember { MutableInteractionSource() }
                val on = i == current
                Text(
                    stringResource(l),
                    color = if (on) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp),
                    modifier = Modifier.focusRing(interaction, 5.dp)
                        .background(if (on) ShashaColors.ButtonPrimaryBg else ShashaColors.TrackChip, RoundedCornerShape(5.dp))
                        .clickable(interaction, indication = null, role = Role.RadioButton) { onPick(i) }
                        .semantics { selected = on }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun SmallButton(text: String, description: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.size(20.dp).focusRing(interaction, 5.dp).background(ShashaColors.TrackChip, RoundedCornerShape(5.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp)) }
}

@Composable
private fun languageLabel(t: TrackChoice): String {
    val lang = t.language?.let { Locale.forLanguageTag(it) }
    return t.format.label ?: lang?.getDisplayLanguage(lang)?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.titlecase(lang) }
        ?: stringResource(R.string.vod_audio_unknown)
}

@Composable
private fun audioDetail(t: TrackChoice): String {
    val f = t.format
    val channels = when (f.channelCount) {
        1 -> stringResource(R.string.player_mono)
        2 -> stringResource(R.string.player_stereo)
        in 3..16 -> stringResource(R.string.player_surround, f.channelCount - 1)
        else -> null
    }
    val codec = when (f.sampleMimeType) {
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> "DTS"
        MimeTypes.AUDIO_MPEG -> "MP3"
        MimeTypes.AUDIO_OPUS -> "Opus"
        else -> f.sampleMimeType?.substringAfter('/')?.uppercase(Locale.ROOT)
    }
    return listOfNotNull(channels, codec).joinToString(" · ")
}

@Composable
private fun qualityName(h: Int): String = when (h) { 2160 -> "4K"; else -> "${h}p" }

@Composable
private fun qualityDetail(h: Int): String = stringResource(
    when (h) { 2160 -> R.string.vod_quality_4k_d; 1080 -> R.string.vod_quality_1080_d; 720 -> R.string.vod_quality_720_d; else -> R.string.vod_quality_480_d },
)
