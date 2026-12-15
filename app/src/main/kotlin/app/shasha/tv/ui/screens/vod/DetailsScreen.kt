package app.shasha.tv.ui.screens.vod

import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.model.Quality
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamFormat
import app.shasha.core.model.StreamKind
import app.shasha.core.service.WatchRules
import app.shasha.tv.R
import app.shasha.tv.data.EpisodeInfo
import app.shasha.tv.data.StreamOption
import app.shasha.tv.data.TitleRef
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.VodArt
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.vodplayer.clockTime
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.delay

/** 03-04 Details: hero, seasons and episodes on the left, every stream best first on the right. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DetailsScreen(
    vm: DetailsViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onPlay: (ref: TitleRef, season: Int, episode: Int, streamIndex: Int) -> Unit,
    onTrailer: (youTubeId: String, title: String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val inList by vm.inList.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val d = state.details
    val series = vm.series
    val playButton = remember { FocusRequester() }
    val trailerButton = remember { FocusRequester() }
    val listButton = remember { FocusRequester() }
    var playFocused by remember { mutableStateOf(false) }
    // What opened the screen on top (Trailer or an episode), so Back lands focus there again.
    var returnFocus by rememberSaveable { mutableStateOf<String?>(null) }
    val episodeFocus = remember { mutableMapOf<String, FocusRequester>() }
    val start = if (series && d != null) remember(d, progress) { vm.startEpisode(d) } else null
    val seasons = d?.seasons.orEmpty()

    fun play(e: EpisodeInfo?, streamIndex: Int = -1) = onPlay(vm.ref, e?.season ?: -1, e?.episode ?: -1, streamIndex)
    fun shiftSeason(delta: Int) {
        val i = seasons.indexOf(state.season)
        seasons.getOrNull(i + delta)?.let(vm::selectSeason)
    }

    val watchedLabel = stringResource(R.string.details_mark_watched)
    val unwatchedLabel = stringResource(R.string.details_mark_unwatched)
    val addLabel = stringResource(R.string.vod_add_to_list)
    val removeLabel = stringResource(R.string.vod_remove_from_list)
    val trailerLabel = stringResource(R.string.details_trailer)
    val target = if (series) state.episode else null
    // No playable stream for what Play would start: the screen starts on Trailer (or My list) instead.
    val noStreams = d != null && !state.streamsLoading && state.streams.none { it.playable } && (!series || state.episode == start)
    val firstFocus = when {
        !noStreams -> playButton
        vm.trailerId != null -> trailerButton
        else -> listButton
    }
    LaunchedEffect(noStreams) { if (noStreams && playFocused) runCatching { firstFocus.requestFocus() } }
    RemoteActions(
        options = listOfNotNull(
            RemoteOption(if (vm.isWatched(target)) unwatchedLabel else watchedLabel, colorKey = ColorKey.Blue) { vm.toggleWatched(target) }.takeIf { d != null },
            RemoteOption(if (inList) removeLabel else addLabel) { vm.toggleList() },
            vm.trailerId?.let { id -> RemoteOption(trailerLabel) { onTrailer(id, d?.title ?: vm.ref.title) } },
            RemoteOption(stringResource(R.string.details_next_season)) { shiftSeason(1) }.takeIf { series && seasons.size > 1 },
            RemoteOption(stringResource(R.string.details_previous_season)) { shiftSeason(-1) }.takeIf { series && seasons.size > 1 },
        ),
        onAction = { a -> if (a is RemoteAction.Tab && series) { shiftSeason(a.delta); true } else false },
    )

    val dest = if (series) RailDest.Series else RailDest.Movies
    MenuShell(
        active = dest,
        backdrop = PlaceholderArt.backdropFor(vm.ref.key),
        hints = listOfNotNull(
            Hint(HintKey.Ok, stringResource(if (playFocused) R.string.details_hint_play else R.string.hint_select)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), watchedLabel),
            Hint(HintKey.Pill("◀ ▶"), stringResource(R.string.details_hint_season)).takeIf { series && seasons.size > 1 },
            Hint(HintKey.Pill("▶"), stringResource(R.string.details_hint_streams)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        background = {
            VodArt(d?.backdrop, vm.ref.key, poster = false, 960.dp, 540.dp, Modifier.fillMaxSize(), fallback = d?.poster)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to ShashaColors.DetailsScrimLeft, 0.4f to ShashaColors.HeroScrimMid, 0.7f to ShashaColors.DetailsScrimFaint, 1f to ShashaColors.DetailsScrimRight)))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(min = 260.dp).background(Brush.verticalGradient(0f to Color.Transparent, 1f to ShashaColors.HeroScrimBottom)))
        },
        solidHints = false,
    ) {
        when {
            state.error -> PageMessage(stringResource(R.string.vod_err_load), stringResource(R.string.err_body_network), stringResource(R.string.err_retry), vm::load)
            d == null -> Column(Modifier.padding(top = 60.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroTitle(vm.ref.title, size = 44.sp)
                Text(stringResource(R.string.details_loading), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
            }
            else -> {
                // Hero.
                Column(Modifier.padding(top = 60.dp).width(470.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val what = stringResource(if (series) R.string.vod_series else R.string.vod_movie)
                    Kicker(d.metaFrom?.let { stringResource(R.string.details_kicker, what, it) } ?: what, if (series) ShashaColors.KickerSeries else ShashaColors.Accent, dot = false)
                    HeroTitle(d.title, size = 44.sp)
                    val length = if (series) seasons.filter { it > 0 }.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.vod_seasons, it, it) } else runtimeLabel(d.runtimeMin)
                    DotMeta(
                        listOfNotNull(d.yearLabel, d.genres.take(2).joinToString(" · ").ifEmpty { null }, length),
                        tags = listOfNotNull(qualityLabel(d.quality), d.rating?.takeIf { it.isNotBlank() && it != "0" }?.let { "★ $it" }),
                    )
                    Synopsis(d.plot, maxLines = 3, fontSize = 10.sp, width = 430.dp)
                    Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                        val movieProgress = if (!series) progress[vm.itemKey(null)]?.takeIf { it.positionMs > 0 && !WatchRules.isWatched(it.positionMs, it.durationMs) } else null
                        val cta = when {
                            start != null && progress[vm.itemKey(start)]?.positionMs?.let { it > 0 } == true -> stringResource(R.string.vod_resume_episode, start.season, start.episode)
                            start != null -> stringResource(R.string.vod_play_episode, start.season, start.episode)
                            movieProgress != null -> stringResource(R.string.vod_resume)
                            else -> stringResource(R.string.vod_play)
                        }
                        HeroPlay(cta, { play(start) }, Modifier.focusRequester(playButton).onFocusChanged { playFocused = it.isFocused })
                        HeroSecondary(trailerLabel, { vm.trailerId?.let { returnFocus = FOCUS_TRAILER; onTrailer(it, d.title) } }, Modifier.focusRequester(trailerButton), enabled = vm.trailerId != null)
                        ListButton(inList, vm::toggleList, Modifier.focusRequester(listButton))
                    }
                }
                // Seasons and episodes.
                if (series && d.episodes.isNotEmpty()) {
                    Column(Modifier.padding(top = 300.dp).width(530.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LazyRow(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            itemsIndexed(seasons) { _, s ->
                                SeasonPill(if (s == 0) stringResource(R.string.details_specials) else stringResource(R.string.details_season_n, s), s == state.season) { vm.selectSeason(s) }
                            }
                        }
                        val eps = d.episodes.filter { it.season == state.season }
                        val list = rememberLazyListState()
                        LaunchedEffect(state.season) {
                            val i = eps.indexOfFirst { it == start }.coerceAtLeast(0)
                            list.scrollToItem(i)
                        }
                        LazyRow(Modifier.focusRestorer(), state = list, horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = 8.dp)) {
                            itemsIndexed(eps, key = { _, e -> e.itemSuffix }) { _, e ->
                                val requester = remember(e.itemSuffix) { FocusRequester().also { episodeFocus[e.itemSuffix] = it } }
                                EpisodeCard(
                                    e, vm.ref.key, d.backdrop, vm.share(e), vm.isWatched(e),
                                    Modifier.focusRequester(requester).remoteOptions(
                                        listOf(RemoteOption(if (vm.isWatched(e)) unwatchedLabel else watchedLabel, colorKey = ColorKey.Blue) { vm.toggleWatched(e) }),
                                    ),
                                    onFocused = { vm.focusEpisode(e) },
                                    onClick = { returnFocus = FOCUS_EPISODE + e.itemSuffix; play(e) },
                                )
                            }
                        }
                    }
                }
                // Streams.
                StreamsPanel(
                    Modifier.align(Alignment.TopEnd).padding(top = 60.dp),
                    title = state.episode?.takeIf { series }?.let { stringResource(R.string.details_streams_for, stringResource(R.string.vod_episode_code, it.season, it.episode)) } ?: stringResource(R.string.details_streams),
                    loading = state.streamsLoading,
                    streams = state.streams,
                    resumeMs = progress[vm.itemKey(state.episode?.takeIf { series })]?.positionMs?.takeIf { it > 0 },
                    onPick = { s ->
                        when {
                            s.playable -> play(state.episode?.takeIf { series }, state.streams.indexOf(s))
                            s.candidate.kind == StreamKind.P2P -> Toast.makeText(context, R.string.details_p2p_toast, Toast.LENGTH_SHORT).show()
                            else -> Toast.makeText(context, R.string.details_unsupported_toast, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }
    }
    LaunchedEffect(d != null) {
        if (d == null) return@LaunchedEffect
        delay(48)
        val back = returnFocus
        val target = when {
            back == FOCUS_TRAILER && vm.trailerId != null -> trailerButton
            back != null && back.startsWith(FOCUS_EPISODE) -> episodeFocus[back.removePrefix(FOCUS_EPISODE)]
            else -> null
        }
        if (target == null || runCatching { target.requestFocus() }.isFailure) runCatching { firstFocus.requestFocus() }
    }
}

@Composable
private fun SeasonPill(text: String, on: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Text(
        text, color = if (on) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary, maxLines = 1,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp),
        modifier = Modifier.focusRing(interaction, 12.dp)
            .background(if (on) ShashaColors.ButtonPrimaryBg else ShashaColors.SeasonOff, RoundedCornerShape(12.dp))
            .border(0.5.dp, ShashaColors.SearchPillBorder, RoundedCornerShape(12.dp))
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { selected = on }
            .padding(horizontal = 11.dp, vertical = 5.dp),
    )
}

@Composable
private fun EpisodeCard(
    e: EpisodeInfo,
    titleKey: String,
    fallbackArt: String?,
    share: Float?,
    watched: Boolean,
    modifier: Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val meta = listOfNotNull(e.durationSec?.takeIf { it > 0 }?.let { stringResource(R.string.vod_minutes, (it + 59) / 60) }, e.released).joinToString(" · ")
    val watchedText = stringResource(R.string.details_watched)
    Column(
        modifier.width(125.dp).focusRing(interaction, 6.dp)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull("E${e.episode} · ${e.title}", meta.ifEmpty { null }, watchedText.takeIf { watched }).joinToString(", ") },
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(125.dp, 70.5.dp).clip(RoundedCornerShape(6.dp))) {
            VodArt(e.thumbnail ?: fallbackArt, titleKey + e.itemSuffix, poster = false, 125.dp, 70.5.dp, Modifier.fillMaxSize())
            if (watched) {
                Text(
                    watchedText, color = ShashaColors.Watched,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.sp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).background(ShashaColors.CardBadge, RoundedCornerShape(2.5.dp)).padding(horizontal = 4.dp, vertical = 1.5.dp),
                )
            }
            ProgressLine(if (watched) 1f else share ?: 0f, Modifier.align(Alignment.BottomStart).fillMaxWidth(), height = 2.dp)
        }
        Column(Modifier.padding(horizontal = 1.dp), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text("E${e.episode} · ${e.title}", color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
            if (meta.isNotEmpty()) Text(meta, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
    }
}

/** Right panel, 280 dp: every stream from all sources, best first; P2P greyed out as not supported. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun StreamsPanel(
    modifier: Modifier,
    title: String,
    loading: Boolean,
    streams: List<StreamOption>,
    resumeMs: Long?,
    onPick: (StreamOption) -> Unit,
) {
    Column(
        modifier.width(280.dp).background(ShashaColors.StreamsPanel, RoundedCornerShape(12.dp))
            .border(0.5.dp, ShashaColors.StreamsBorder, RoundedCornerShape(12.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(Modifier.padding(bottom = 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp))
            Text(stringResource(R.string.details_streams_sub), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        }
        when {
            loading && streams.isEmpty() -> Text(stringResource(R.string.details_streams_loading), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp), modifier = Modifier.padding(vertical = 10.dp))
            streams.isEmpty() -> Text(stringResource(R.string.details_streams_none), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp, lineHeight = 12.sp), modifier = Modifier.padding(vertical = 10.dp))
            else -> LazyColumn(Modifier.heightIn(max = 250.dp).focusRestorer(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(streams, key = { _, s -> s.candidate.historyKey }) { i, s -> StreamRow(s, best = i == 0 && s.playable) { onPick(s) } }
            }
        }
        Text(
            resumeMs?.let { stringResource(R.string.details_streams_note_resume, clockTime(it)) } ?: stringResource(R.string.details_streams_note),
            color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp, lineHeight = 9.5.sp),
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun StreamRow(s: StreamOption, best: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val c = s.candidate
    val q = c.quality.takeIf { it != Quality.UNKNOWN }?.label ?: "—"
    val kind = when (s.sourceKind) {
        SourceKind.STREMIO_ADDON -> "Stremio"
        SourceKind.XTREAM -> "Xtream"
        SourceKind.M3U -> "M3U"
        else -> ""
    }
    val name = listOf(kind, s.sourceName).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    val info = when (c.kind) {
        StreamKind.P2P -> stringResource(R.string.details_p2p)
        StreamKind.YOUTUBE -> "YouTube"
        StreamKind.EXTERNAL -> stringResource(R.string.details_external)
        // Only Live TV channels hold these, and they are swapped for the addon's links before anything lists them.
        StreamKind.LOOKUP -> ""
        StreamKind.DIRECT -> listOfNotNull(
            c.detail.lineSequence().firstOrNull { it.isNotBlank() }?.take(60) ?: c.label.takeIf { it.isNotBlank() && it != s.sourceName },
            formatLabel(c.format),
            stringResource(R.string.details_custom_headers).takeIf { c.headers.keys.any { !it.equals("User-Agent", true) } },
        ).joinToString(" · ")
    }
    val tag = if (s.playable) stringResource(R.string.details_ready) else stringResource(R.string.details_not_supported)
    val (qbg, qfg) = when {
        !s.playable -> ShashaColors.StreamQualityOff to ShashaColors.TextMuted
        best -> ShashaColors.Accent to ShashaColors.ButtonPrimaryFg
        c.quality.rank >= Quality.FHD_1080.rank -> ShashaColors.ButtonPrimaryBg to ShashaColors.ButtonPrimaryFg
        else -> ShashaColors.StreamQualityPlain to ShashaColors.TextPrimary
    }
    Row(
        Modifier.fillMaxWidth().alpha(if (s.playable) 1f else 0.6f).focusRing(interaction, 7.dp)
            .background(if (best) ShashaColors.StreamRowOn else ShashaColors.StreamRow, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = listOf(q, name, info, tag).filter { it.isNotBlank() }.joinToString(", ") }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            q, color = qfg, textAlign = TextAlign.Center,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp),
            modifier = Modifier.width(36.dp).background(qbg, RoundedCornerShape(4.dp)).padding(vertical = 3.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
            if (info.isNotBlank()) Text(info, color = ShashaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
        Text(tag, color = if (s.playable) ShashaColors.Watched else ShashaColors.Warning, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.sp))
    }
}

private fun formatLabel(f: StreamFormat): String? = when (f) {
    StreamFormat.HLS -> "HLS"
    StreamFormat.DASH -> "DASH"
    StreamFormat.MPEG_TS -> "MPEG-TS"
    StreamFormat.PROGRESSIVE -> null
    StreamFormat.UNKNOWN -> null
}

private const val FOCUS_TRAILER = "trailer"
private const val FOCUS_EPISODE = "ep:"
