package app.shasha.tv.ui.screens.onboarding

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import app.shasha.tv.ui.components.LocalPhoneLink
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaFocus

/*
 * Shared onboarding layout (01-02 … 01-09), design px ÷ 2: header at 80/22, ObSteps at 80/55,
 * left column 80…360 from y 115, content 400…880 from y 115, footer 26 from the bottom.
 */

/** Design source colours used only by the onboarding files. */
internal object ObColors {
    /** Upcoming step label (ObSteps.dc.html #8A96A3). */
    val StepTodo = Color(0xFF8A96A3)
    /** Upcoming step bar (.16) and dot (.12). */
    val StepBar = Color(0x29FFFFFF)
    val StepDot = Color(0x1FFFFFFF)
    /** Back button and value chips (.10). */
    val Soft = Color(0x1AFFFFFF)
    /** Dark form panel rgba(8,11,16,.75). */
    val Panel = Color(0xBF080B10)
    /** Input background rgba(5,7,10,.6) and border (.16). */
    val InputBg = Color(0x9905070A)
    val InputBorder = Color(0x29FFFFFF)
    /** Profile "Add" card .04. */
    val Faint = Color(0x0AFFFFFF)
    val StremioPanel = Color(0xD1161230)
    val StremioBorder = Color(0x40C3A8FF)
    val StremioSoft = Color(0x29C3A8FF)
    val StremioTick = Color(0x33C3A8FF)
    val TeamSelected = Color(0x297FD49B)
    val Ok = Color(0xB8143C23)
}

private val Scrim = Brush.horizontalGradient(0f to Color(0xF205070A), .45f to Color(0xD605070A), 1f to Color(0xA805070A))
private val ScrimRtl = Brush.horizontalGradient(0f to Color(0xA805070A), .55f to Color(0xD605070A), 1f to Color(0xF205070A))

@Composable
fun ObScaffold(
    step: ObStep,
    kicker: String,
    title: String,
    body: String,
    onBack: () -> Unit,
    primaryLabel: String,
    onPrimary: () -> Unit,
    primaryFocus: FocusRequester,
    modifier: Modifier = Modifier,
    kickerColor: Color = ShashaColors.Accent,
    onSkip: (() -> Unit)? = null,
    primaryEnabled: Boolean = true,
    leftExtras: @Composable ColumnScope.() -> Unit = {},
    phone: ObPhoneSpec = ObPhoneSpec(),
    content: @Composable ColumnScope.() -> Unit,
) {
    ObPhone(step, kicker, title, body, primaryLabel, onBack, onPrimary, onSkip, primaryEnabled, spec = phone)
    Box(modifier.fillMaxSize().background(ShashaColors.Bg)) {
        Image(painterResource(step.backdrop), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(if (LocalLayoutDirection.current == LayoutDirection.Rtl) ScrimRtl else Scrim))

        ObHeader(step, Modifier.padding(start = 80.dp, end = 80.dp, top = 22.dp))
        ObSteps(step, Modifier.padding(start = 80.dp, end = 80.dp, top = 55.dp))

        Column(Modifier.padding(start = 80.dp, top = 115.dp).width(280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(kicker.uppercase(), color = kickerColor, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = .14.em))
            Text(title, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 28.sp))
            Text(body, color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 10.sp, lineHeight = 15.5.sp))
            Column(Modifier.padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(5.dp), content = leftExtras)
        }

        Column(
            Modifier.padding(start = 400.dp, end = 80.dp, top = 115.dp, bottom = 75.dp).fillMaxSize().focusGroup(),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            content = content,
        )

        ObFooter(onBack, primaryLabel, onPrimary, primaryFocus, onSkip, primaryEnabled, Modifier.align(Alignment.BottomStart).padding(start = 80.dp, end = 80.dp, bottom = 26.dp))
    }
    BackHandler(onBack = onBack)
}

@Composable
internal fun ObHeader(step: ObStep, modifier: Modifier, note: String? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(20.dp).background(ShashaColors.Accent, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.shasha_mark_on_accent), null, Modifier.size(15.5.dp))
        }
        Text(
            stringResource(R.string.ob_wordmark), color = ShashaColors.TextPrimary,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = (-0.01).em),
        )
        // The wordmark and "· Setup" read as one line in 01-02: 3 dp apart, not the 7 dp icon gap.
        Text(stringResource(R.string.ob_setup), color = ShashaColors.TextMuted, modifier = Modifier.offset(x = (-4).dp), style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp))
        Spacer(Modifier.weight(1f))
        if (note != null) {
            Text(note, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        } else if (step.number <= ObStep.entries.size - 1) {
            val left = if (step.minutesLeft > 0) stringResource(R.string.ob_minutes_left, step.minutesLeft) else stringResource(R.string.ob_under_a_minute)
            Text(stringResource(R.string.ob_step_of, step.number, ObStep.entries.size, left), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        }
    }
}

/** ObSteps (09-04): 9 segments, done = accent + ✓, current = white, upcoming = faint. */
@Composable
fun ObSteps(current: ObStep, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(28.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        ObStep.entries.forEach { s ->
            val done = s.number < current.number
            val on = s == current
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.fillMaxWidth().height(2.5.dp).background(if (done) ShashaColors.Accent else if (on) ShashaColors.TextPrimary else ObColors.StepBar, RoundedCornerShape(1.5.dp)))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        Modifier.size(12.dp).background(if (done) ShashaColors.Accent else if (on) ShashaColors.TextPrimary else ObColors.StepDot, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) Image(painterResource(R.drawable.ic_check), null, Modifier.size(7.dp), colorFilter = ColorFilter.tint(ShashaColors.Bg))
                        else Text(
                            s.number.toString(), color = if (on) ShashaColors.Bg else ShashaColors.TextMuted,
                            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp),
                        )
                    }
                    Text(
                        stringResource(s.label), maxLines = 1,
                        color = if (on) ShashaColors.TextPrimary else if (done) ShashaColors.TextSecondary else ObColors.StepTodo,
                        style = TextStyle(fontFamily = BodyFamily, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, fontSize = 7.sp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ObFooter(
    onBack: () -> Unit,
    primaryLabel: String,
    onPrimary: () -> Unit,
    primaryFocus: FocusRequester,
    onSkip: (() -> Unit)?,
    primaryEnabled: Boolean,
    modifier: Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        ShashaButton(
            stringResource(R.string.hint_back), onBack,
            padding = PaddingValues(horizontal = 13.dp, vertical = 8.dp), fontSize = 9.5f, radius = 7.dp,
            leading = { tint -> Image(painterResource(R.drawable.ic_chevron_left), null, Modifier.size(9.dp), colorFilter = ColorFilter.tint(tint)) },
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(15.dp).background(ShashaColors.TextPrimary, CircleShape), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.key_ok), color = ShashaColors.Bg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.ExtraBold, fontSize = 5.5.sp))
            }
            Text(stringResource(R.string.ob_hint_choose), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
            Box(Modifier.padding(start = 5.dp).size(15.dp).background(ObColors.StepBar, CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_chevron_left), null, Modifier.size(7.dp), colorFilter = ColorFilter.tint(ShashaColors.TextPrimary))
            }
            Text(stringResource(R.string.ob_hint_back), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
        }
        if (onSkip != null) {
            ShashaButton(
                stringResource(R.string.ob_skip), onSkip, kind = ButtonKind.Ghost,
                padding = PaddingValues(horizontal = 11.dp, vertical = 8.dp), fontSize = 9f, radius = 7.dp,
            )
        }
        ShashaButton(
            primaryLabel, onPrimary, Modifier.focusRequester(primaryFocus), kind = ButtonKind.Primary,
            padding = PaddingValues(horizontal = 18.dp, vertical = 8.dp), fontSize = 10f, radius = 7.dp, enabled = primaryEnabled,
            trailing = { tint -> Image(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(9.dp), colorFilter = ColorFilter.tint(tint)) },
        )
    }
}

/**
 * Card that can be picked (radio cards, tiles). Selected = accent tint + accent ring 2 px out;
 * focused = the standard focus ring, slightly further out, and a 4 % zoom.
 */
@Composable
fun SelectCard(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    radius: Dp = 9.dp,
    role: Role = Role.RadioButton,
    selectedBg: Color = ShashaColors.RowSelected,
    idleBg: Color = ShashaColors.Row,
    ringColor: Color = ShashaColors.Accent,
    showSelectionRing: Boolean = true,
    description: String? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val selectedText = stringResource(R.string.a11y_selected)
    Box(
        modifier
            .focusRing(interaction, radius, scale = 1.03f)
            .drawWithContent {
                drawContent()
                if (selected && showSelectionRing && !focused) {
                    val w = ShashaFocus.RingWidth.toPx()
                    val out = 2.dp.toPx() + w / 2
                    drawRoundRect(ringColor, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(radius.toPx() + out), style = Stroke(w))
                }
            }
            .background(if (selected) selectedBg else idleBg, RoundedCornerShape(radius))
            .clickable(interaction, indication = null, role = role, onClick = onClick)
            .semantics {
                if (selected) stateDescription = selectedText
                description?.let { contentDescription = it }
            },
    ) { content(focused) }
}

/** Switch drawn inside a row that is itself the focus target (64×36 px). */
@Composable
fun SwitchVisual(checked: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.size(32.dp, 18.dp).background(if (checked) ShashaColors.Accent else ShashaColors.SwitchOff, CircleShape)) {
        Box(Modifier.offset(x = if (checked) 16.dp else 2.dp, y = 2.dp).size(14.dp).background(Color.White, CircleShape))
    }
}

/** A whole-row toggle (title, optional subtitle, switch). OK flips it. */
@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    background: Color = ShashaColors.Row,
    padding: PaddingValues = PaddingValues(horizontal = 9.dp, vertical = 8.dp),
    titleSize: Float = 9f,
    leading: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val on = stringResource(R.string.a11y_on)
    val off = stringResource(R.string.a11y_off)
    Row(
        modifier
            .focusRing(interaction, 7.dp)
            .background(background, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Switch) { onToggle(!checked) }
            .semantics(mergeDescendants = true) { stateDescription = if (checked) on else off }
            .padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(title, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = titleSize.sp))
            subtitle?.let { Text(it, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp)) }
        }
        SwitchVisual(checked)
    }
}

/** Title + subtitle on the left, value chip on the right (Region, Clock). */
@Composable
fun ValueRow(title: String, subtitle: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(interaction, 7.dp)
            .background(ShashaColors.Row, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(title, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
            Text(subtitle, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
        Text(
            value, color = ShashaColors.TextPrimary,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp),
            modifier = Modifier.background(ObColors.Soft, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 4.5.dp),
        )
    }
}

enum class ChipMark { None, Check, Box }

/** Pill chip (start screens, languages, sports): selected = white with dark text. */
@Composable
fun ObChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, mark: ChipMark = ChipMark.None, fontSize: Float = 8f) {
    val interaction = remember { MutableInteractionSource() }
    val fg = if (selected) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary
    val selectedText = stringResource(R.string.a11y_selected)
    Row(
        modifier
            .focusRing(interaction, 11.dp)
            .background(if (selected) ShashaColors.ButtonPrimaryBg else ObColors.Soft, RoundedCornerShape(11.dp))
            .clickable(interaction, indication = null, role = Role.Checkbox, onClick = onClick)
            .semantics(mergeDescendants = true) { if (selected) stateDescription = selectedText }
            .padding(horizontal = if (mark == ChipMark.Box) 10.dp else 10.dp, vertical = if (mark == ChipMark.Box) 6.dp else 5.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        when (mark) {
            ChipMark.Box -> Box(Modifier.size(9.dp).border(1.dp, fg, RoundedCornerShape(2.5.dp)), contentAlignment = Alignment.Center) {
                if (selected) Image(painterResource(R.drawable.ic_check), null, Modifier.size(7.dp), colorFilter = ColorFilter.tint(fg))
            }
            ChipMark.Check -> if (selected) Image(painterResource(R.drawable.ic_check), null, Modifier.size(6.dp), colorFilter = ColorFilter.tint(fg))
            ChipMark.None -> Unit
        }
        Text(label, color = fg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = fontSize.sp))
    }
}

/**
 * Text field for the remote. D-pad focus lands on the frame; OK starts typing with the system keyboard
 * (our own on-screen keyboard arrives in milestone 8); Done or Next returns focus to the frame.
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Uri,
    imeAction: ImeAction = ImeAction.Done,
    labelStyle: TextStyle = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp, color = ShashaColors.TextMuted),
    gap: Dp = 3.dp,
    fieldPadding: Dp = 7.dp,
) {
    val frame = remember { FocusRequester() }
    val inner = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val keyboard = LocalSoftwareKeyboardController.current
    val style = TextStyle(fontFamily = BodyFamily, fontSize = 9.5.sp, color = ShashaColors.TextPrimary)
    // A paired phone's keyboard (CASTING `text`) fills this field while it has focus.
    val phone = LocalPhoneLink.current
    val phoneOwner = remember { Any() }
    val latestChange by rememberUpdatedState(onValueChange)
    DisposableEffect(phone) { onDispose { phone?.blurText(phoneOwner) } }

    LaunchedEffect(editing) {
        if (editing) { inner.requestFocus(); keyboard?.show() }
    }
    val stopEditing = { editing = false; keyboard?.hide(); frame.requestFocus() }
    val focusManager = LocalFocusManager.current
    // The keyboard closed with Back (not Done) leaves the field in typing mode: the next Back returns to the
    // field instead of leaving the screen, and Up / Down leave the field, so a remote is never stuck in it.
    BackHandler(enabled = editing) { stopEditing() }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        Text(label, style = labelStyle)
        Box(
            Modifier
                .fillMaxWidth()
                .onFocusChanged { if (it.hasFocus) phone?.focusText(phoneOwner) { t -> latestChange(t) } else phone?.blurText(phoneOwner) }
                .focusRequester(frame)
                .focusRing(interaction, 6.dp)
                .background(ObColors.InputBg, RoundedCornerShape(6.dp))
                .border(1.dp, if (editing) ShashaColors.Accent else ObColors.InputBorder, RoundedCornerShape(6.dp))
                .clickable(interaction, indication = null, role = Role.Button) { editing = true }
                .semantics { contentDescription = label }
                .padding(horizontal = 9.dp, vertical = fieldPadding),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = style,
                cursorBrush = SolidColor(ShashaColors.Accent),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, imeAction = imeAction, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onAny = { stopEditing() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(inner)
                    .focusProperties { canFocus = editing }
                    .onFocusChanged { if (!it.isFocused && editing) editing = false }
                    .onPreviewKeyEvent { e ->
                        val dir = when (e.key) { Key.DirectionDown -> FocusDirection.Down; Key.DirectionUp -> FocusDirection.Up; else -> null }
                        if (dir == null || e.type != KeyEventType.KeyDown) false else { stopEditing(); focusManager.moveFocus(dir); true }
                    },
                decorationBox = { field ->
                    Box {
                        if (value.isEmpty()) Text(placeholder, color = ShashaColors.TextMuted.copy(alpha = .7f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        field()
                    }
                },
            )
        }
    }
}

/** Section label inside the content area ("POPULAR IN YOUR REGION"). */
@Composable
fun ObSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier = modifier, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = .12.em))
}

/** Small icon tile used by preference rows. */
@Composable
fun IconTile(@DrawableRes icon: Int, tint: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(22.dp).background(ShashaColors.IconTile, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        Image(painterResource(icon), null, Modifier.size(11.dp), colorFilter = ColorFilter.tint(tint))
    }
}
