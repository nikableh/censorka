package moe.nikableh.censorka.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.DialogScrim
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.text

/** Frame 39, from the layer menu. The ViewModel checks the name and says why Rename is unavailable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RenameLayerDialog(
    dialog: EditorDialog.RenameLayer,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val field = rememberTextFieldState(dialog.text)
    val focus = remember { FocusRequester() }
    val currentOnTextChange by rememberUpdatedState(onTextChange)
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect { currentOnTextChange(it) } }
    LaunchedEffect(focus) {
        field.edit { selectAll() }
        focus.requestFocus()
    }
    BasicAlertDialog(onDismissRequest = onDismiss, modifier = modifier) {
        DialogScrim()
        Surface(
            modifier = Modifier.width(ComponentSizes.dialogWidth),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = Elevations.level4,
        ) {
            Column(modifier = Modifier.padding(start = Spacing.s24, top = Spacing.s24, end = Spacing.s24, bottom = Spacing.s20)) {
                SheetTitle(stringResource(R.string.rename_layer_title))
                val reason = (dialog.confirm as? Availability.Unavailable)?.reason
                val container = MaterialTheme.colorScheme.surfaceContainerHigh
                // The floating label adds about 8 dp above the border, so 12 dp here is the frames' 20 dp to the border
                OutlinedTextField(
                    state = field,
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.s12).focusRequester(focus),
                    textStyle = MaterialTheme.typography.bodyLarge,
                    label = { Text(stringResource(R.string.rename_layer_field)) },
                    supportingText = reason?.let { { Text(it.text()) } },
                    isError = reason != null,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    onKeyboardAction = { if (dialog.confirm.isAvailable) onConfirm() },
                    shape = MaterialTheme.shapes.extraSmall,
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = container,
                            unfocusedContainerColor = container,
                            errorContainerColor = container,
                        ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.s24),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
                ) {
                    DialogTextButton(stringResource(R.string.action_cancel), true, onDismiss)
                    DialogTextButton(stringResource(R.string.rename_layer_confirm), dialog.confirm.isAvailable, onConfirm)
                }
            }
        }
    }
}
