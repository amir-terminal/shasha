package app.shasha.tv.ui.screens.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.shasha.core.cast.FieldKind
import app.shasha.core.cast.PhoneAction
import app.shasha.core.cast.PhoneActions
import app.shasha.core.cast.PhoneEvent
import app.shasha.core.cast.PhoneField
import app.shasha.core.cast.PhoneForm
import app.shasha.core.cast.PhoneOption
import app.shasha.core.cast.PhoneStatus
import app.shasha.tv.R
import app.shasha.tv.ui.components.PhoneMirror

/**
 * What a setup step adds to its phone form (Set up from my phone, 01-01): fields, extra buttons, a status line,
 * and what to do when the phone changes them. Back, Skip and the primary button come from the step itself.
 */
class ObPhoneSpec(
    val fields: List<PhoneField> = emptyList(),
    val actions: List<PhoneAction> = emptyList(),
    val status: PhoneStatus? = null,
    val onField: (id: String, value: String) -> Unit = { _, _ -> },
    val onAction: (id: String) -> Unit = {},
)

/** Shows one setup step on a paired phone; the phone's Back, Skip and primary buttons do what the TV's do. */
@Composable
internal fun ObPhone(
    step: ObStep,
    kicker: String,
    title: String,
    body: String,
    primaryLabel: String,
    onBack: () -> Unit,
    onPrimary: () -> Unit,
    onSkip: (() -> Unit)? = null,
    primaryEnabled: Boolean = true,
    skipLabel: String? = null,
    spec: ObPhoneSpec = ObPhoneSpec(),
) {
    val actions = buildList {
        addAll(spec.actions)
        add(PhoneAction(PhoneActions.BACK, stringResource(R.string.hint_back)))
        if (onSkip != null) add(PhoneAction(PhoneActions.SKIP, skipLabel ?: stringResource(R.string.ob_skip)))
        add(PhoneAction(PhoneActions.NEXT, primaryLabel, primary = true, enabled = primaryEnabled))
    }
    val form = PhoneForm(
        screen = "setup",
        step = step.number,
        steps = ObStep.entries.size,
        stepLabel = stringResource(step.label),
        stepLabels = obStepLabels(),
        kicker = kicker,
        title = title,
        body = body,
        fields = spec.fields,
        actions = actions,
        status = spec.status,
    )
    PhoneMirror(form) { e ->
        when (e) {
            is PhoneEvent.Action -> when (e.id) {
                PhoneActions.BACK -> onBack()
                PhoneActions.SKIP -> onSkip?.invoke()
                PhoneActions.NEXT -> if (primaryEnabled) onPrimary()
                else -> spec.onAction(e.id)
            }
            is PhoneEvent.Field -> spec.onField(e.id, e.value)
            else -> Unit
        }
    }
}

/** Every step's name, for the phone's progress bar ([upTo] limits it, as on Welcome's outline). */
@Composable
internal fun obStepLabels(upTo: ObStep = ObStep.DONE): List<String> =
    ObStep.entries.filter { it <= upTo }.map { stringResource(it.label) }

/** A text field for the phone. Secrets ([echo] false) only say whether they are filled. */
internal fun phoneText(id: String, kind: FieldKind, label: String, value: String, echo: Boolean = true, placeholder: String = "") =
    PhoneField(id, kind, label, value = if (echo) value else "", filled = !echo && value.isNotEmpty(), placeholder = placeholder)

internal fun phoneToggle(id: String, label: String, on: Boolean, sub: String = "") =
    PhoneField(id, FieldKind.TOGGLE, label, sub = sub, value = on.toString())

internal fun phoneChoice(id: String, label: String, value: String, options: List<Pair<String, String>>, sub: String = "") =
    PhoneField(id, FieldKind.CHOICE, label, sub = sub, value = value, options = options.map { PhoneOption(it.first, it.second) })

internal fun phoneMulti(id: String, label: String, selected: Collection<String>, options: List<Pair<String, String>>) =
    PhoneField(id, FieldKind.MULTI, label, selected = selected.toList(), options = options.map { PhoneOption(it.first, it.second) })

internal fun phoneNote(id: String, text: String) = PhoneField(id, FieldKind.NOTE, text)

/** The status line under a phone form for a Test connection result. */
internal fun TestUi?.phoneStatus(idle: String?, running: String): PhoneStatus? = when (this) {
    null -> idle?.let { PhoneStatus(it) }
    TestUi.Running -> PhoneStatus(running, PhoneStatus.BUSY)
    is TestUi.Ok -> PhoneStatus(text, PhoneStatus.OK)
    is TestUi.Failed -> PhoneStatus(text, PhoneStatus.WARN)
}
