package moe.nikableh.censorka.editor

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.ui.NumberDialogFrame
import moe.nikableh.censorka.ui.NumberKeyboard
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.numberFieldColours
import moe.nikableh.censorka.ui.rememberOpeningFocus
import moe.nikableh.censorka.ui.text
import moe.nikableh.censorka.ui.wholeNumber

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
        suffix = stringResource(R.string.pixels_suffix),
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

private const val ANGLE_DIGITS = 3
