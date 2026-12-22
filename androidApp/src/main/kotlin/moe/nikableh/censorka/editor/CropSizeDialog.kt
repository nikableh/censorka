package moe.nikableh.censorka.editor

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.geometry.CropSide
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.text
import kotlin.math.max

/** Typed from the size under crop's title. The line under each field names what fits, and turns red with its field. */
@Composable
fun CropSizeDialog(
    dialog: EditorDialog.CropSize,
    onType: (CropSide, String) -> Unit,
    onKeepRatioChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NumberDialogFrame(
        title = stringResource(R.string.crop_size_title),
        confirm = dialog.confirm,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = modifier,
        actionsGap = Spacing.s16,
    ) {
        // In here, since the dialog's content comes up after an effect outside it has run
        val focus = remember { FocusRequester() }
        LaunchedEffect(focus) { focus.requestFocus() }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
            SizeField(CropSide.Width, dialog, onType, onConfirm, Modifier.weight(1f).focusRequester(focus))
            // Level with the borders, which lie under the floating labels
            Box(Modifier.padding(top = Spacing.s8).height(Sizes.row), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.crop_size_times),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            SizeField(CropSide.Height, dialog, onType, onConfirm, Modifier.weight(1f))
        }
        Row(
            modifier =
                Modifier
                    .padding(top = Spacing.s12)
                    .fillMaxWidth()
                    .heightIn(min = Sizes.touchTarget)
                    .clip(MaterialTheme.shapes.small)
                    .toggleable(value = dialog.ratio != null, role = Role.Switch, onValueChange = onKeepRatioChange),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s16),
        ) {
            Text(
                text = stringResource(R.string.crop_size_keep_ratio),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = dialog.ratio != null, onCheckedChange = null)
        }
    }
}

/**
 * Selects its number when it gains the focus, so typing replaces it. It reports what the user types, and shows what the
 * ViewModel puts on this side while the other one is typed.
 */
@Composable
private fun SizeField(
    side: CropSide,
    dialog: EditorDialog.CropSize,
    onType: (CropSide, String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val text = dialog.text(side)
    val state = rememberTextFieldState(text)
    // The number put here from the state, which must not come back as typed. Null once the user types
    var followed by remember { mutableStateOf<String?>(text) }
    val currentOnType by rememberUpdatedState(onType)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect {
            if (it != followed) {
                followed = null
                currentOnType(side, it)
            }
        }
    }
    LaunchedEffect(text, dialog.typing) {
        if (dialog.typing != side && !state.text.contentEquals(text)) {
            followed = text
            state.setTextAndPlaceCursorAtEnd(text)
        }
    }
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    // An effect runs after the tap that gave the focus has put the cursor down
    LaunchedEffect(focused) { if (focused) state.edit { selectAll() } }
    val range = dialog.ranges.getValue(side)
    val refused = side in dialog.refused
    val refusal = UnavailableReason.PixelsOutOfRange.text()
    val digits =
        dialog.edit.orientedSize
            .let { max(it.width, it.height) }
            .toString()
            .length
    OutlinedTextField(
        state = state,
        modifier = modifier.semantics { if (refused) error(refusal) },
        textStyle = MaterialTheme.typography.bodyLarge,
        label = { Text(stringResource(if (side == CropSide.Width) R.string.crop_size_width else R.string.crop_size_height)) },
        suffix = { Text(stringResource(R.string.grow_step_suffix)) },
        supportingText = { Text(stringResource(R.string.crop_size_range, range.first, range.last)) },
        isError = refused,
        inputTransformation = wholeNumber(digits),
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = NumberKeyboard,
        onKeyboardAction = { if (dialog.confirm.isAvailable) onDone() },
        interactionSource = interactions,
        shape = MaterialTheme.shapes.extraSmall,
        colors = numberFieldColours(),
    )
}
