package app.shasha.tv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaType
import app.shasha.tv.ui.theme.Tokens

/** Dimmed full-screen layer with a centred glass dialog. Back closes it. */
@Composable
fun DialogFrame(onDismiss: () -> Unit, width: androidx.compose.ui.unit.Dp = 260.dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(ShashaColors.Bg.copy(alpha = .8f)), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.width(width), tint = ShashaColors.GlassRailOpen, radius = Tokens.Radius.Dialog, padding = PaddingValues(16.dp)) {
            content()
        }
    }
    BackHandler(onBack = onDismiss)
}

/** Pick one value from a list (region, clock format). Focus starts on the current value. */
@Composable
fun ChoiceDialog(title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val start = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (selected - 3).coerceAtLeast(0))
    DialogFrame(onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = ShashaColors.TextPrimary, style = ShashaType.ScreenTitle)
            LazyColumn(Modifier.heightIn(max = 300.dp), state = list, verticalArrangement = Arrangement.spacedBy(3.dp), contentPadding = PaddingValues(4.dp)) {
                itemsIndexed(options) { i, label ->
                    ChoiceRow(label, i == selected, { onPick(i) }, if (i == selected) Modifier.focusRequester(start) else Modifier)
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { start.requestFocus() } }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(interaction, 6.dp)
            .background(if (focused) ShashaColors.Control else if (selected) ShashaColors.RowSelected else ShashaColors.Row, RoundedCornerShape(6.dp))
            .clickable(interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            // Fixed height: Arabic and other scripts with taller font metrics would otherwise grow the row.
            .height(27.5.dp)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label, color = if (selected) ShashaColors.Accent else ShashaColors.TextPrimary,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 9.sp),
        )
    }
}

/** Asks before something that can't be undone (Clear all…). Focus starts on the safe choice. */
@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, cancel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val safe = remember { FocusRequester() }
    DialogFrame(onDismiss, width = 280.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = ShashaColors.TextPrimary, style = ShashaType.ScreenTitle)
            Text(body, color = ShashaColors.TextSecondary, style = ShashaType.Body)
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShashaButton(cancel, onDismiss, Modifier.focusRequester(safe), kind = ButtonKind.Primary)
                ShashaButton(confirm, onConfirm, kind = ButtonKind.Danger)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { safe.requestFocus() } }
}
