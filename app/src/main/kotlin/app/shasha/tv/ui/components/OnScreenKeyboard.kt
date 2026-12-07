package app.shasha.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors

/**
 * The 6 × 6 search keyboard of 03-05 (a–z, 1–9, 0) with Space, Delete and Clear below.
 * The keys stay left to right in Arabic too, like the letters on them. [first] focuses the key that opens
 * focused ("n" in the design is only where the sample's focus happened to be; "a" is used here).
 */
@Composable
fun OnScreenKeyboard(
    onKey: (String) -> Unit,
    onSpace: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    first: FocusRequester = remember { FocusRequester() },
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            KEYS.chunked(6).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEachIndexed { c, k ->
                        KeyCap(k, { onKey(k) }, Modifier.weight(1f).then(if (r == 0 && c == 0) Modifier.focusRequester(first) else Modifier), fontSize = 11f)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            KeyCap(stringResource(R.string.search_space), onSpace, Modifier.weight(1f), fontSize = 8.5f)
            KeyCap(stringResource(R.string.search_delete), onDelete, Modifier.weight(1f), fontSize = 8.5f)
            KeyCap(stringResource(R.string.search_clear), onClear, Modifier.weight(1f), fontSize = 8.5f)
        }
    }
}

@Composable
private fun KeyCap(label: String, onClick: () -> Unit, modifier: Modifier, fontSize: Float, height: Dp = 29.dp) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier.fillMaxWidth().height(height)
            .focusRing(interaction, 5.dp)
            .background(if (focused) ShashaColors.KeyFocused else ShashaColors.White9, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = fontSize.sp))
    }
}

private val KEYS = "abcdefghijklmnopqrstuvwxyz1234567890".map { it.toString() }
