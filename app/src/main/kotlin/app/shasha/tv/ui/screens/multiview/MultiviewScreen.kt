package app.shasha.tv.ui.screens.multiview

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.Text
import app.shasha.core.multiview.Direction
import app.shasha.core.multiview.Multiview
import app.shasha.core.multiview.MultiviewLayout
import app.shasha.core.multiview.TileRect
import app.shasha.core.sports.Game
import app.shasha.tv.R
import app.shasha.tv.data.OnNow
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.playback.MvTile
import app.shasha.tv.playback.TileStatus
import app.shasha.tv.ui.components.ConfirmDialog
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.screens.player.MiniList
import app.shasha.tv.ui.screens.player.match.clockText
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaMotion
import kotlinx.coroutines.delay

/**
 * Multiview (05-06). Arrows move between tiles and the sound follows; OK plays the tile full screen; ▼ from the
 * bottom row goes into the control bar (layouts, Change channel, Full screen, Hide), which hides after a few
 * seconds and comes back on any key; Back plays the selected tile full screen. Hold OK has every action.
 */
@Composable
fun MultiviewScreen(vm: MultiviewViewModel, onFullScreen: (String?) -> Unit) {
    val tiles by vm.tiles.collectAsStateWithLifecycle()
    val players by vm.players.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val warning by vm.warning.collectAsStateWithLifecycle()
    val ready by vm.ready.collectAsStateWithLifecycle()
    val games by vm.games.collectAsStateWithLifecycle()
    val list by vm.list.collectAsStateWithLifecycle()
    val onNow by vm.onNow.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val res = LocalResources.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    var bar by remember { mutableStateOf(true) }
    var inBar by remember { mutableStateOf(false) }
    var picking by remember { mutableIntStateOf(-1) }
    var lastKey by remember { mutableLongStateOf(0L) }
    val root = remember { FocusRequester() }
    val barFirst = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            if (e is MvEvent.OverLimit) {
                android.widget.Toast.makeText(context, res.getQuantityString(R.plurals.mv_limit_toast, e.allowed, e.account, e.allowed), android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    LifecycleStartEffect(Unit) {
        vm.resume()
        onStopOrDispose { vm.pause() }
    }
    DisposableEffect(Unit) {
        val view = (context as? android.app.Activity)?.window?.decorView
        view?.keepScreenOn = true
        onDispose { view?.keepScreenOn = false }
    }
    // The bar hides after a few seconds without a key; focus goes back to the tiles.
    LaunchedEffect(bar, lastKey, picking) {
        if (!bar || picking >= 0) return@LaunchedEffect
        delay(ShashaMotion.OsdHideMs.toLong())
        bar = false
        if (inBar) { inBar = false; runCatching { root.requestFocus() } }
    }
    LaunchedEffect(ready, warning, picking) {
        if (ready && warning == null && picking < 0 && !inBar) { delay(16); runCatching { root.requestFocus() } }
    }

    fun touch() { lastKey = System.nanoTime(); bar = true }
    fun full(i: Int = selected) = onFullScreen(vm.fullScreen(i))
    fun pick(i: Int = selected) { picking = i; inBar = false }
    fun toTiles() { inBar = false; runCatching { root.requestFocus() } }
    fun layoutTo(l: MultiviewLayout) { vm.setLayout(l); touch() }

    val tile = tiles.getOrNull(selected) ?: MvTile()
    val label = tile.channel?.let { c -> stringResource(R.string.mv_tile, selected + 1, layout.tiles, "${c.number} ${c.name}", stringResource(R.string.mv_audio)) }
        ?: stringResource(R.string.mv_tile_empty, selected + 1, layout.tiles)
    RemoteActions(
        options = listOf(
            RemoteOption(stringResource(R.string.mv_full), enabled = tile.channel != null) { full() },
            RemoteOption(stringResource(if (tile.channel == null) R.string.mv_add else R.string.mv_change)) { pick() },
            RemoteOption(stringResource(R.string.mv_remove), enabled = tile.channel != null && tiles.count { it.channel != null } > 1) { vm.remove(selected) },
            RemoteOption(stringResource(R.string.mv_grid)) { layoutTo(MultiviewLayout.GRID) },
            RemoteOption(stringResource(R.string.mv_main)) { layoutTo(MultiviewLayout.MAIN) },
            RemoteOption(stringResource(R.string.mv_side)) { layoutTo(MultiviewLayout.SIDE) },
            RemoteOption(stringResource(if (bar) R.string.mv_hide else R.string.mv_show)) { if (bar) { bar = false; toTiles() } else touch() },
        ),
    ) { a ->
        touch()
        a is RemoteAction.Info
    }

    BackHandler {
        when {
            picking >= 0 -> picking = -1
            else -> full()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(ShashaColors.MvBg)) {
        val w = maxWidth
        val h = maxHeight
        Box(
            Modifier.fillMaxSize().focusRequester(root).focusable()
                .semantics {
                    contentDescription = label
                    liveRegion = LiveRegionMode.Polite
                }
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    touch()
                    val d = when (e.key) {
                        Key.DirectionLeft -> if (rtl) Direction.RIGHT else Direction.LEFT
                        Key.DirectionRight -> if (rtl) Direction.LEFT else Direction.RIGHT
                        Key.DirectionUp -> Direction.UP
                        Key.DirectionDown -> Direction.DOWN
                        else -> null
                    }
                    when {
                        d != null -> {
                            val to = Multiview.move(layout, selected, d)
                            if (to != null) vm.select(to)
                            else if (d == Direction.DOWN) { bar = true; inBar = true; runCatching { barFirst.requestFocus() } }
                            true
                        }
                        e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter -> {
                            if (tile.channel != null) full() else pick()
                            true
                        }
                        else -> false
                    }
                },
        ) {
            if (ready) {
                layout.rects.forEachIndexed { i, r ->
                    val t = tiles.getOrNull(i) ?: MvTile()
                    TileView(
                        t, players.getOrNull(i), r, w, h, rtl,
                        focused = i == selected && !inBar && picking < 0,
                        game = t.channel?.key?.let { games[it] },
                        now = t.channel?.key?.let { onNow[it] },
                    )
                }
            }
        }

        if (ready && bar) {
            ControlBar(
                layout, barFirst, hasChannel = tile.channel != null,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 27.dp)
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown) touch()
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) { toTiles(); true } else false
                    }
                    .onFocusChanged { if (it.hasFocus) inBar = true },
                onLayout = ::layoutTo,
                onChange = { pick() },
                onFull = { full() },
                onHide = { bar = false; toTiles() },
            )
        } else if (ready) {
            Text(
                stringResource(R.string.mv_show),
                Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 27.dp)
                    .background(ShashaColors.MvChipSoft, RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 6.dp),
                style = body(7.5.sp, FontWeight.SemiBold, ShashaColors.MvText),
            )
        }

        if (picking >= 0) {
            Box(Modifier.fillMaxSize().background(ShashaColors.MvScrim))
            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight()) {
                MiniList(
                    title = stringResource(R.string.mv_pick),
                    list = list,
                    current = tiles.getOrNull(picking)?.channel?.key,
                    onNow = onNow,
                    onLoad = vm::loadOnNow,
                    onPick = { c -> vm.change(picking, c); vm.select(picking); picking = -1 },
                    onClose = { picking = -1 },
                )
            }
        }

        warning?.let { wn ->
            ConfirmDialog(
                title = pluralStringResource(R.plurals.mv_limit_title, wn.allowed, wn.account, wn.allowed),
                body = pluralStringResource(R.plurals.mv_limit_body, wn.used, wn.used),
                confirm = stringResource(R.string.mv_limit_continue),
                cancel = pluralStringResource(R.plurals.mv_limit_fewer, wn.keep.size, wn.keep.size),
                onConfirm = vm::acceptLimit,
                onDismiss = vm::keepWithinLimit,
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TileView(
    t: MvTile, player: ExoPlayer?, r: TileRect, w: Dp, h: Dp, rtl: Boolean,
    focused: Boolean, game: Game?, now: OnNow?,
) {
    // Mirrored in right-to-left: the first tile is on the right.
    val x = if (rtl) w * (1f - r.right) else w * r.x
    val shape = RoundedCornerShape(5.dp)
    // Text stays inside the overscan safe area where a tile touches the screen's edge.
    val startEdge = if (rtl) r.right >= 0.999f else r.x <= 0.001f
    val endEdge = if (rtl) r.x <= 0.001f else r.right >= 0.999f
    val padStart = if (startEdge) 48.dp else 9.dp
    val padEnd = if (endEdge) 48.dp else 8.dp
    val padTop = if (r.y <= 0.001f) 27.dp else 8.dp
    val padBottom = if (r.bottom >= 0.999f) 27.dp else 8.dp
    val small = r.w < 0.4f
    val c = t.channel
    Box(Modifier.offset(x = x, y = h * r.y).size(w * r.w, h * r.h).clip(shape).background(ShashaColors.MvTile)) {
        if (player != null && (t.status == TileStatus.PLAYING || t.status == TileStatus.LOADING)) {
            ContentFrame(player, Modifier.fillMaxSize(), keepContentOnReset = true)
        }
        if (t.status != TileStatus.PLAYING) {
            Column(Modifier.align(Alignment.Center).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (c != null) ChannelLogo(c, if (small) 28.dp else 44.dp, 8.dp, 10.sp)
                Text(
                    stringResource(
                        when (t.status) {
                            TileStatus.EMPTY -> R.string.mv_add
                            TileStatus.LOADING -> R.string.mv_loading
                            TileStatus.FAILED -> R.string.mv_failed
                            TileStatus.NO_DECODER -> R.string.mv_no_decoder
                            TileStatus.PLAYING -> R.string.mv_loading
                        },
                    ),
                    textAlign = TextAlign.Center, style = body(if (small) 7.5.sp else 9.sp, color = ShashaColors.MvSub),
                )
            }
        }
        // Top start: the game's score; top end: Audio / Muted.
        if (game != null) {
            Row(
                Modifier.align(Alignment.TopStart).padding(start = padStart, top = padTop)
                    .background(ShashaColors.MvChip, RoundedCornerShape(4.5.dp)).padding(horizontal = 6.dp, vertical = 3.5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${game.home.short} ${game.homeScore ?: 0} – ${game.awayScore ?: 0} ${game.away.short}", maxLines = 1, style = body(if (small) 7.sp else 8.sp, FontWeight.Bold, ShashaColors.MvText))
                Text(clockText(game), maxLines = 1, style = body(if (small) 7.sp else 8.sp, FontWeight.Bold, ShashaColors.MvClock))
            }
        }
        if (c != null) AudioChip(focused, Modifier.align(Alignment.TopEnd).padding(end = padEnd, top = padTop))
        if (c != null) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(start = padStart, bottom = padBottom, end = padEnd)
                    .background(ShashaColors.MvChipSoft, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!small) ChannelLogo(c, 20.dp, 4.5.dp, 6.sp)
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text("${c.number} · ${c.name}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(if (small) 7.5.sp else 8.5.sp, FontWeight.SemiBold, ShashaColors.MvText))
                    now?.let { Text(it.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(if (small) 6.5.sp else 7.sp, color = ShashaColors.MvSub)) }
                }
            }
        }
        // The board's ring: 5 px inside the tile's edge.
        if (focused) Box(Modifier.fillMaxSize().border(2.5.dp, ShashaColors.MvRing, shape))
    }
}

@Composable
private fun AudioChip(on: Boolean, modifier: Modifier) {
    val fg = if (on) ShashaColors.MvAudioText else ShashaColors.MvMuted
    Row(
        modifier.background(if (on) ShashaColors.MvRing else ShashaColors.MvChipSoft, RoundedCornerShape(4.5.dp)).padding(horizontal = 6.dp, vertical = 3.5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Speaker(on, fg)
        Text(stringResource(if (on) R.string.mv_audio else R.string.mv_muted), style = body(7.sp, FontWeight.Bold, fg))
    }
}

/** The board's speaker: waves when it has the sound, a cross when muted. */
@Composable
private fun Speaker(on: Boolean, color: Color) {
    Canvas(Modifier.size(9.dp)) {
        val s = size.width / 24f
        val stroke = Stroke(width = 2.2f * s, cap = StrokeCap.Round)
        val body = Path().apply { moveTo(4 * s, 9 * s); lineTo(8 * s, 9 * s); lineTo(13 * s, 5 * s); lineTo(13 * s, 19 * s); lineTo(8 * s, 15 * s); lineTo(4 * s, 15 * s); close() }
        drawPath(body, color, style = stroke)
        if (on) {
            drawArc(color, -60f, 120f, false, Offset(12 * s, 9 * s), androidx.compose.ui.geometry.Size(6 * s, 6 * s), style = stroke)
            drawArc(color, -60f, 120f, false, Offset(10.5f * s, 6.5f * s), androidx.compose.ui.geometry.Size(11 * s, 11 * s), style = stroke)
        } else {
            drawLine(color, Offset(16 * s, 9 * s), Offset(21 * s, 15 * s), stroke.width, StrokeCap.Round)
            drawLine(color, Offset(21 * s, 9 * s), Offset(16 * s, 15 * s), stroke.width, StrokeCap.Round)
        }
    }
}

@Composable
private fun ControlBar(
    layout: MultiviewLayout, first: FocusRequester, hasChannel: Boolean, modifier: Modifier,
    onLayout: (MultiviewLayout) -> Unit, onChange: () -> Unit, onFull: () -> Unit, onHide: () -> Unit,
) {
    Row(
        modifier.background(ShashaColors.MvBar, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.mv_title), Modifier.padding(horizontal = 4.dp), style = body(7.5.sp, FontWeight.Bold, ShashaColors.MvMuted).copy(letterSpacing = .1.em))
        listOf(
            Triple(MultiviewLayout.GRID, R.string.mv_grid, "M0 0h14v9H0zM16 0h14v9H16zM0 11h14v9H0zM16 11h14v9H16z"),
            Triple(MultiviewLayout.MAIN, R.string.mv_main, "M0 0h21v20H0zM23 0h7v6h-7zM23 7h7v6h-7zM23 14h7v6h-7z"),
            Triple(MultiviewLayout.SIDE, R.string.mv_side, "M0 4h14v12H0zM16 4h14v12H16z"),
        ).forEach { (l, text, icon) ->
            val on = l == layout
            BarButton(
                stringResource(text), on, if (on) Modifier.focusRequester(first) else Modifier,
                icon = icon, onClick = { onLayout(l) },
            )
        }
        Box(Modifier.width(0.5.dp).height(18.dp).background(ShashaColors.MvDivider))
        BarButton(stringResource(if (hasChannel) R.string.mv_change else R.string.mv_add), false, Modifier, onClick = onChange)
        BarButton(stringResource(R.string.mv_full), true, Modifier, enabled = hasChannel, onClick = onFull)
        BarButton(stringResource(R.string.mv_hide), false, Modifier, onClick = onHide)
    }
}

@Composable
private fun BarButton(text: String, light: Boolean, modifier: Modifier, icon: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val fg = if (light) ShashaColors.MvButtonOnText else ShashaColors.MvText
    Row(
        modifier.focusRing(interaction, cornerRadius = 6.dp)
            .clickable(interaction, null, enabled = enabled, onClick = onClick)
            .background(if (light) ShashaColors.MvButtonOn else ShashaColors.MvButton, RoundedCornerShape(6.dp))
            .padding(horizontal = if (icon != null) 8.dp else 9.dp, vertical = if (icon != null) 5.dp else 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) LayoutIcon(icon, fg)
        Text(text, maxLines = 1, style = body(8.sp, if (light && icon == null) FontWeight.Bold else FontWeight.SemiBold, fg))
    }
}

/** The board's layout pictograms (30 × 20 SVG paths of rectangles). */
@Composable
private fun LayoutIcon(d: String, color: Color) {
    val rects = remember(d) {
        Regex("M([\\d.]+) ([\\d.]+)h([\\d.]+)v([\\d.]+)[Hh]-?[\\d.]+z").findAll(d).map { m ->
            val (x, y, w, h) = m.destructured
            floatArrayOf(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat())
        }.toList()
    }
    Canvas(Modifier.size(15.dp, 10.dp)) {
        val s = size.width / 30f
        rects.forEach { r -> drawRect(color, Offset(r[0] * s, r[1] * s), androidx.compose.ui.geometry.Size(r[2] * s, r[3] * s)) }
    }
}

private fun body(size: TextUnit, weight: FontWeight = FontWeight.Normal, color: Color = ShashaColors.MvText) =
    TextStyle(fontFamily = BodyFamily, fontWeight = weight, fontSize = size, color = color)
