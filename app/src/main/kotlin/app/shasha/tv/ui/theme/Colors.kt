package app.shasha.tv.ui.theme

import androidx.compose.ui.graphics.Color

/*
 * Named colours used by screens. Values come from the generated [Tokens] (design/tokens.json).
 * The few marked "design source" are not in tokens.json but are used verbatim by the .dc.html sources.
 */
object ShashaColors {
    val Bg = Tokens.Colors.Bg
    val TextPrimary = Tokens.Colors.TextPrimary
    val TextSecondary = Tokens.Colors.TextSecondary
    val TextMuted = Tokens.Colors.TextMuted
    val TextFaint = Tokens.Colors.TextFaint
    /** Rail labels when expanded, design source Rail.dc.html. */
    val TextRail = Color(0xFFE8EDF2)
    /** Welcome body copy, design source Welcome.dc.html. */
    val TextBody = Color(0xFFD5DDE5)
    val Accent = Tokens.Colors.Accent
    val OnAccent = Tokens.Colors.AccentOnAccent
    val Live = Tokens.Colors.Live
    val OnLive = Tokens.Colors.LiveOn
    val Success = Tokens.Colors.Success
    val Warning = Tokens.Colors.Warning
    val Stremio = Tokens.Colors.Stremio
    val Cast = Tokens.Colors.Cast
    val DangerBg = Tokens.Colors.DangerBg
    val DangerFg = Tokens.Colors.DangerFg
    val Track = Tokens.Colors.Track
    val SwitchOff = Tokens.Colors.SwitchOff
    val Row = Tokens.Colors.Row
    val RowSelected = Tokens.Colors.RowSelected
    val Control = Tokens.Colors.Control
    val PanelSolid = Tokens.Colors.PanelSolid

    val ButtonPrimaryBg = Tokens.Colors.ButtonPrimaryBg
    val ButtonPrimaryFg = Tokens.Colors.ButtonPrimaryFg
    val ButtonSecondaryBg = Tokens.Colors.ButtonSecondaryBg
    val ButtonSecondaryBorder = Tokens.Colors.ButtonSecondaryBorder
    /** Focused secondary button, design source StyleGuide.dc.html (.24 / .30). */
    val ButtonSecondaryFocusedBg = Color(0x3DFFFFFF)
    val ButtonSecondaryFocusedBorder = Color(0x4DFFFFFF)

    val GlassBorder = Tokens.Colors.BorderGlass
    /** Phone panel border, design source Welcome.dc.html (.10). */
    val GlassBorderStrong = Color(0x1AFFFFFF)
    val Glass = Tokens.Colors.Glass
    val GlassStrong = Tokens.Colors.GlassStrong
    val GlassLight = Tokens.Colors.GlassLight
    val GlassPanel = Tokens.Colors.GlassPanel
    val GlassList = Tokens.Colors.GlassList
    val GlassRailRest = Tokens.Colors.GlassRailRest
    val GlassRailOpen = Tokens.Colors.GlassRailOpen
    /** Welcome feature tiles and phone panel, design source Welcome.dc.html (.70 / .88). */
    val Glass70 = Color(0xB3080B10)
    val Glass88 = Color(0xE0080B10)
    val Glass96 = Tokens.Colors.GlassRailOpen
    /** Language chip, design source Welcome.dc.html. */
    val ChipDark = Color(0x8005070A)
    val IconTile = Tokens.Colors.BorderGlass
    /** Hint bar background (Hints.dc.html: solid .92, over video .82). */
    val HintBarSolid = Color(0xEB05070A)
    val HintBarGlass = Color(0xD105070A)
}

object ShashaFocus {
    val RingWidth = Tokens.Focus.RingWidth
    val RingGap = Tokens.Focus.RingOffset
    val RingColor = Tokens.Focus.RingColor
    const val CardScale = 1.04f // Tokens.Focus.CardScale
    val FocusMs = Tokens.Motion.FocusMs
}

object ShashaMotion {
    val PanelMs = Tokens.Motion.PanelMs
    val RailExpandMs = Tokens.Motion.RailExpandMs
    val BackdropFollowMs = Tokens.Motion.BackdropFollowMs
    val BackdropFadeMs = Tokens.Motion.BackdropFadeMs
    val OsdHideMs = Tokens.Motion.OsdHideMs
    val PreviewDebounceMs = Tokens.Motion.PreviewDebounceMs
}
