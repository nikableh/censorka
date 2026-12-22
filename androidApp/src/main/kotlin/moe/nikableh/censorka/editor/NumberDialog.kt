package moe.nikableh.censorka.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.then
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.DialogScrim
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.text

/** Frame 37, opened from Type angle in the ruler menu. */
@Composable
fun RulerAngleDialog(
    dialog: EditorDialog.RulerAngle,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NumberDialog(
        dialog = dialog,
        title = stringResource(R.string.ruler_angle_title),
        field = stringResource(R.string.ruler_angle_field),
        suffix = stringResource(R.string.ruler_angle_suffix),
        supporting = stringResource(R.string.ruler_angle_supporting),
        digits = ANGLE_DIGITS,
        onTextChange = onTextChange,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

/** Typed from the step between Shrink and Grow in frame 19's adjust panel, for the open image only. */
@Composable
fun GrowStepDialog(
    dialog: EditorDialog.GrowStep,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NumberDialog(
        dialog = dialog,
        title = stringResource(R.string.grow_step_title),
        field = stringResource(R.string.grow_step_field),
        suffix = stringResource(R.string.grow_step_suffix),
        supporting = stringResource(R.string.grow_step_supporting),
        digits = GROW_STEP_DIGITS,
        onTextChange = onTextChange,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

/** Typed from the size beside the brush's slider. The field names the sizes the image allows. */
@Composable
fun BrushSizeDialog(
    dialog: EditorDialog.BrushSize,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NumberDialog(
        dialog = dialog,
        title = stringResource(if (dialog.erasing) R.string.eraser_size else R.string.brush_size),
        field = stringResource(R.string.brush_size_field, dialog.widths.first, dialog.widths.last),
        suffix = stringResource(R.string.grow_step_suffix),
        supporting = stringResource(R.string.brush_size_supporting),
        digits = "${dialog.widths.last}".length,
        onTextChange = onTextChange,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

/**
 * One whole number field with the number keyboard up, as frame 37 draws it. The ViewModel checks the text and says
 * why Set is unavailable, and the reason takes the [supporting] line's place.
 */
@Composable
private fun NumberDialog(
    dialog: EditorDialog.TextDialog,
    title: String,
    field: String,
    suffix: String,
    supporting: String,
    digits: Int,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberTextFieldState(dialog.text)
    val currentOnTextChange by rememberUpdatedState(onTextChange)
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect { currentOnTextChange(it) } }
    val reason = (dialog.confirm as? Availability.Unavailable)?.reason
    NumberDialogFrame(title, dialog.confirm, onConfirm, onDismiss, modifier) {
        OutlinedTextField(
            state = state,
            modifier = Modifier.fillMaxWidth().focusRequester(rememberOpeningFocus()),
            textStyle = MaterialTheme.typography.bodyLarge,
            label = { Text(field) },
            suffix = { Text(suffix) },
            supportingText = { Text(reason?.text() ?: supporting) },
            isError = reason != null,
            inputTransformation = wholeNumber(digits),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = NumberKeyboard,
            onKeyboardAction = { if (dialog.confirm.isAvailable) onConfirm() },
            shape = MaterialTheme.shapes.extraSmall,
            colors = numberFieldColours(),
        )
    }
}

/** Frame 37 round the fields in [content], with Cancel and a Set that waits for [confirm]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NumberDialogFrame(
    title: String,
    confirm: Availability,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    actionsGap: Dp = Spacing.s24,
    content: @Composable ColumnScope.() -> Unit,
) {
    BasicAlertDialog(onDismissRequest = onDismiss, modifier = modifier) {
        DialogScrim()
        Surface(
            modifier = Modifier.width(ComponentSizes.dialogWidth),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = Elevations.level4,
        ) {
            Column(modifier = Modifier.padding(start = Spacing.s24, top = Spacing.s24, end = Spacing.s24, bottom = Spacing.s20)) {
                SheetTitle(title)
                // A field's floating label adds about 8 dp above the border, so 12 dp here is the frames' 20 dp to the border
                Spacer(Modifier.height(Spacing.s12))
                content()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = actionsGap),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
                ) {
                    DialogTextButton(stringResource(R.string.action_cancel), true, onDismiss)
                    DialogTextButton(stringResource(R.string.action_set), confirm.isAvailable, onConfirm)
                }
            }
        }
    }
}

/**
 * Goes on the field a dialog opens with. Call it inside the dialog, whose content comes up only after the effects outside
 * it have run, so a request made there finds no field.
 */
@Composable
internal fun rememberOpeningFocus(): FocusRequester {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) { focus.requestFocus() }
    return focus
}

@Composable
internal fun numberFieldColours(): TextFieldColors {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = container,
        unfocusedContainerColor = container,
        errorContainerColor = container,
    )
}

internal fun wholeNumber(digits: Int): InputTransformation =
    InputTransformation.maxLength(digits).then {
        if (!asCharSequence().all { it in '0'..'9' }) revertAllChanges()
    }

internal val NumberKeyboard = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)

@Composable
internal fun DialogTextButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = Sizes.control),
        contentPadding = PaddingValues(horizontal = Spacing.s12),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = if (enabled) MaterialTheme.colorScheme.primary else CensorkaTheme.colors.onSurfaceDisabled,
        )
    }
}

private const val ANGLE_DIGITS = 3
private const val GROW_STEP_DIGITS = 3
