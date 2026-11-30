package app.shasha.tv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaType
import app.shasha.tv.ui.theme.Tokens

/**
 * Options menu opened by Hold OK (or MENU). Not drawn in the design: built from the glass panel and
 * row styles of the Style guide (09-01); see docs/PROGRESS.md. Colour-key actions show their square.
 */
@Composable
fun OptionsMenu(options: List<RemoteOption>, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(ShashaColors.Bg.copy(alpha = .45f))) {
        GlassPanel(
            Modifier.align(Alignment.CenterEnd).padding(end = 48.dp).width(210.dp),
            tint = ShashaColors.GlassStrong,
            radius = Tokens.Radius.Dialog,
            padding = androidx.compose.foundation.layout.PaddingValues(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.options_title),
                    color = ShashaColors.TextMuted,
                    style = ShashaType.Kicker,
                    modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 6.dp),
                )
                options.forEachIndexed { i, option ->
                    OptionRow(option, if (i == 0) Modifier.focusRequester(first) else Modifier) {
                        onDismiss()
                        option.onSelect()
                    }
                }
            }
        }
    }
    BackHandler(onBack = onDismiss)
    LaunchedEffect(Unit) { first.requestFocus() }
}

@Composable
private fun OptionRow(option: RemoteOption, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(Tokens.Radius.Row)
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(interaction, Tokens.Radius.Row)
            .background(if (focused) ShashaColors.RowSelected else ShashaColors.Bg.copy(alpha = 0f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp)
            .height(26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            option.label,
            color = if (focused) ShashaColors.Accent else ShashaColors.TextPrimary,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium, fontSize = 9.5.sp),
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        option.colorKey?.let {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(9.dp).background(colourKeyColor(it), RoundedCornerShape(2.5.dp)))
        }
    }
}
