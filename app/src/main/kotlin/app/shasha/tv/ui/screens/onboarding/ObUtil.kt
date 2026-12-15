package app.shasha.tv.ui.screens.onboarding

import androidx.annotation.PluralsRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.pluralStringResource
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun <T> StateFlow<T>.collectStateFlowValue(): State<T> = collectAsStateWithLifecycle()

@Composable
internal fun pluralStringResourceCompat(@PluralsRes id: Int, count: Int): String = pluralStringResource(id, count, count)
