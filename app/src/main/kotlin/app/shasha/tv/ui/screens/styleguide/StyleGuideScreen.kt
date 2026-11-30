package app.shasha.tv.ui.screens.styleguide

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.ui.components.ArtCard
import app.shasha.tv.ui.components.Badge
import app.shasha.tv.ui.components.BadgeStyle
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.Chip
import app.shasha.tv.ui.components.GlassPanel
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintBar
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.KeyGlyph
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.ToggleSwitch
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaType
import app.shasha.tv.ui.theme.Tokens

/**
 * Debug Style guide (09-01): colours, type, buttons, cards, glass, badges and remote keys, all live
 * components. Extra row at the bottom: right-to-left preview and reduce motion switches.
 * Design copy is the board's own documentation text, kept in English (debug only).
 */
@Composable
fun StyleGuideScreen(
    forceRtl: Boolean,
    onForceRtl: (Boolean) -> Unit,
    reduceMotion: Boolean,
    onReduceMotion: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val toast = { text: String -> Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
    val blue = stringResource(R.string.sg_toast_blue)
    val yellow = stringResource(R.string.sg_toast_yellow)
    val favourite = stringResource(R.string.sg_action_favourite)
    val details = stringResource(R.string.sg_action_details)
    RemoteActions(
        options = listOf(
            RemoteOption(favourite, ColorKey.Blue) { toast(blue) },
            RemoteOption(details, ColorKey.Yellow) { toast(yellow) },
        ),
    )
    val first = remember { FocusRequester() }

    Box(Modifier.fillMaxSize().background(ShashaColors.Bg)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 40.dp, end = 40.dp, top = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Section("COLOUR") { Colours() }
                Section("CARDS · REST / FOCUSED") { Cards(toast) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Section("TYPE") { TypeScale() }
                Section("GLASS OVER ARTWORK") { GlassDemo() }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Section("BUTTONS · REST / FOCUSED") { Buttons(first, toast, favourite, details, blue, yellow) }
                Section("BADGES · REMOTE KEYS") { BadgesAndKeys() }
                Section("DEBUG") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToggleSwitch(forceRtl, onForceRtl, stringResource(R.string.sg_rtl))
                        Caption(stringResource(R.string.sg_rtl))
                        ToggleSwitch(reduceMotion, onReduceMotion, stringResource(R.string.sg_reduce_motion))
                        Caption(stringResource(R.string.sg_reduce_motion))
                    }
                }
            }
        }
        HintBar(
            listOf(
                Hint(HintKey.Ok, stringResource(R.string.hint_select)),
                Hint(HintKey.Back, stringResource(R.string.hint_back)),
                Hint(HintKey.Colour(ColorKey.Blue), favourite),
                Hint(HintKey.Colour(ColorKey.Yellow), details),
                Hint(HintKey.Pill(stringResource(R.string.key_hold_ok)), stringResource(R.string.hint_options)),
            ),
            Modifier.align(Alignment.BottomCenter),
        )
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = ShashaColors.TextSecondary, style = ShashaType.Kicker.copy(letterSpacing = ShashaType.Kicker.letterSpacing * 1.3f))
        content()
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp, lineHeight = 10.5.sp))
}

private data class Swatch(val name: String, val color: Color, val hex: String)

@Composable
private fun Colours() {
    val swatches = listOf(
        Swatch("Black", ShashaColors.Bg, "#05070A"), Swatch("Panel", ShashaColors.PanelSolid, "#0B0F14"),
        Swatch("Text", ShashaColors.TextPrimary, "#F2F5F8"), Swatch("Text 2", ShashaColors.TextSecondary, "#C9D2DB"),
        Swatch("Muted", ShashaColors.TextMuted, "#AEB9C4"), Swatch("Focus", ShashaColors.Accent, "#4CC2FF"),
        Swatch("Live", ShashaColors.Live, "#FF8A3D"), Swatch("Success", ShashaColors.Success, "#7FD49B"),
        Swatch("Warning", ShashaColors.Warning, "#FFB547"), Swatch("Stremio", ShashaColors.Stremio, "#C3A8FF"),
        Swatch("Danger", ShashaColors.DangerFg, "#FFB3B3"), Swatch("Off", ShashaColors.SwitchOff, "#3A4654"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        swatches.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { s ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Box(
                            Modifier.fillMaxWidth().height(29.dp)
                                .background(s.color, RoundedCornerShape(7.dp))
                                .border(0.5.dp, ShashaColors.GlassBorder, RoundedCornerShape(7.dp)),
                        )
                        Text(s.name, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 6.5.sp))
                        Text(s.hex, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 5.5.sp))
                    }
                }
            }
        }
        Caption("Blue means focus or selection, nothing else. Orange means live, nothing else. Everything else is artwork, black and glass.")
    }
}

@Composable
private fun TypeScale() {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // The board draws the hero sample at 72 px to fit its column; the real Hero style is 92 px.
        Text("Hero 92", color = ShashaColors.TextPrimary, style = ShashaType.Hero.copy(fontSize = 36.sp, lineHeight = 36.sp), maxLines = 1)
        Text("Screen title 40", color = ShashaColors.TextPrimary, style = ShashaType.ScreenTitle)
        Text("Row title 24", color = ShashaColors.TextPrimary, style = ShashaType.RowTitle)
        Text("Item title 19", color = ShashaColors.TextPrimary, style = ShashaType.ItemTitle)
        Text("Body 18 — descriptions and synopses", color = ShashaColors.TextSecondary, style = ShashaType.Body)
        Text("Meta 15 — times, sources, counts", color = ShashaColors.TextMuted, style = ShashaType.Meta)
        Text("KICKER 14 · CAPS", color = ShashaColors.Accent, style = ShashaType.Kicker)
        Caption("Space Grotesk for titles and numbers · Inter for everything else · body text 14 px minimum · labels and badges 13 px")
    }
}

@Composable
private fun Buttons(
    first: FocusRequester,
    toast: (String) -> Unit,
    favourite: String,
    details: String,
    blue: String,
    yellow: String,
) {
    var tab by remember { mutableIntStateOf(0) }
    var on by remember { mutableStateOf(true) }
    var off by remember { mutableStateOf(false) }
    // Item options: Hold OK on the primary button lists these first, then the screen's colour actions.
    val itemOptions = listOf(RemoteOption("Play from start") { toast("Play from start") })
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShashaButton("Primary", { toast("Primary") }, Modifier.focusRequester(first).remoteOptions(itemOptions), kind = ButtonKind.Primary, radius = 7.dp, padding = SgPadding, fontSize = 9.5f)
            ShashaButton(favourite, { toast(blue) }, kind = ButtonKind.Primary, radius = 7.dp, padding = SgPadding, fontSize = 9.5f)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShashaButton("Secondary", { toast("Secondary") }, radius = 7.dp, padding = SgPadding, fontSize = 9.5f)
            ShashaButton(details, { toast(yellow) }, radius = 7.dp, padding = SgPadding, fontSize = 9.5f)
            ShashaButton("Danger", { toast("Danger") }, kind = ButtonKind.Danger, radius = 7.dp, padding = SgPadding, fontSize = 8.5f)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Tab on", tab == 0, { tab = 0 })
            Chip("Tab off", tab == 1, { tab = 1 })
            ToggleSwitch(on, { on = it }, "Switch on")
            ToggleSwitch(off, { off = it }, "Switch off")
        }
        Caption(stringResource(R.string.sg_options_hint))
    }
}

private val SgPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 15.dp, vertical = 7.5.dp)

@Composable
private fun Cards(toast: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ArtCard(R.drawable.backdrop_ocean, "Ocean", 110.dp, 62.dp, { toast("Ocean") }, progress = .4f)
                ArtCard(R.drawable.backdrop_dunes, "Dunes", 110.dp, 62.dp, { toast("Dunes") }, progress = .65f)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ArtCard(R.drawable.poster_space, "Space", 55.dp, 82.dp, { toast("Space") })
                ArtCard(R.drawable.poster_aurora, "Aurora", 55.dp, 82.dp, { toast("Aurora") })
                Box(Modifier.width(110.dp)) {
                    Caption("Focus = 4 px blue ring, 5 px gap, 4 % zoom (off with Reduce motion). Backdrop and hero follow focus after 300 ms.")
                }
            }
        }
    }
}

@Composable
private fun GlassDemo() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(Tokens.Radius.Card))) {
            Image(painterResource(R.drawable.backdrop_space), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            GlassPanel(
                Modifier.padding(10.dp).width(110.dp).fillMaxSize(),
                radius = 7.dp,
                padding = androidx.compose.foundation.layout.PaddingValues(8.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("PANEL · 80%", color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.sp))
                    GlassRow("Selected row", selected = true)
                    GlassRow("Row", selected = false)
                    GlassRow("Row", selected = false)
                }
            }
            GlassPanel(
                Modifier.align(Alignment.BottomEnd).padding(10.dp).width(115.dp),
                tint = ShashaColors.GlassLight,
                radius = 7.dp,
                padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 7.dp),
            ) {
                Text("Light glass · 55% — chips, search pill, rail at rest", color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
            }
        }
        Caption("Text never sits on raw artwork: a left or bottom scrim, or a glass panel, always goes between them.")
    }
}

@Composable
private fun GlassRow(text: String, selected: Boolean) {
    Text(
        text,
        color = if (selected) ShashaColors.Accent else ShashaColors.TextPrimary,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, fontSize = 8.5.sp),
        modifier = Modifier.fillMaxWidth()
            .background(if (selected) ShashaColors.RowSelected else ShashaColors.Row, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp),
    )
}

@Composable
private fun BadgesAndKeys() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Badge("LIVE", BadgeStyle.Live)
            Badge("4K HDR", BadgeStyle.Outline)
            Badge("NEW EP", BadgeStyle.NewEp)
            Badge("REPLAY", BadgeStyle.Replay)
            Badge("XTREAM", BadgeStyle.Source)
            Badge("STREMIO", BadgeStyle.Stremio)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            KeyGlyph(HintKey.Ok); Caption("Select")
            KeyGlyph(HintKey.Back); Caption("Back")
            KeyGlyph(HintKey.Mic); Caption("Voice")
            ColorKey.entries.forEach { KeyGlyph(HintKey.Colour(it)) }
            Caption("Colour keys")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            KeyGlyph(HintKey.Pill("Hold OK")); Caption("Options")
            KeyGlyph(HintKey.Pill("CH ±")); Caption("Page")
        }
        Caption("Colour-key actions are always also in the Hold OK menu — many remotes have no colour keys.")
        Caption("Motion: focus 120 ms · panels 200 ms · backdrop crossfade 400 ms · OSD hides after 5 s.")
        Caption("Safe area: 96 px left/right, 54 px top/bottom at 1920×1080 · divide by 2 for dp.")
    }
}
