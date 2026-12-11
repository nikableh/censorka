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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.DialogScrim
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.text

/**
 * Frame 40, from Save as template in the layers sheet. It opens with an empty name, and the reason Save is
 * unavailable shows under it.
 */
@Composable
fun SaveTemplateDialog(
    dialog: EditorDialog.SaveTemplate,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TemplateNameDialog(
        title = stringResource(R.string.layers_save_template),
        initialText = dialog.text,
        confirmText = stringResource(R.string.template_save),
        confirm = dialog.confirm,
        onTextChange = onTextChange,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = modifier,
        supporting = stringResource(R.string.template_save_for, dialog.imageSize.width, dialog.imageSize.height),
        body = pluralStringResource(R.plurals.template_save_body, dialog.layerCount, dialog.layerCount),
    )
}

/** Rename in frame 41's menu, with the same checks as Save. */
@Composable
fun RenameTemplateDialog(
    dialog: EditorDialog.RenameTemplate,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TemplateNameDialog(
        title = stringResource(R.string.template_rename_title),
        initialText = dialog.text,
        confirmText = stringResource(R.string.rename_layer_confirm),
        confirm = dialog.confirm,
        onTextChange = onTextChange,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = modifier,
        selectAll = true,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateNameDialog(
    title: String,
    initialText: String,
    confirmText: String,
    confirm: Availability,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    body: String? = null,
    selectAll: Boolean = false,
) {
    val field = rememberTextFieldState(initialText)
    val focus = remember { FocusRequester() }
    val currentOnTextChange by rememberUpdatedState(onTextChange)
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect { currentOnTextChange(it) } }
    LaunchedEffect(focus) {
        if (selectAll) field.edit { selectAll() }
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
                SheetTitle(title)
                val reason = (confirm as? Availability.Unavailable)?.reason
                // An empty name is where the dialog starts, so only a name that went wrong is drawn as an error
                val wrong = reason != null && reason != UnavailableReason.TemplateNameEmpty
                val container = MaterialTheme.colorScheme.surfaceContainerHigh
                // The floating label adds about 8 dp above the border, so 12 dp here is the frames' 20 dp to the border
                OutlinedTextField(
                    state = field,
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.s12).focusRequester(focus),
                    textStyle = MaterialTheme.typography.bodyLarge,
                    label = { Text(stringResource(R.string.rename_layer_field)) },
                    supportingText = supporting?.let { { Text(it) } },
                    isError = wrong,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    onKeyboardAction = { if (confirm.isAvailable) onConfirm() },
                    shape = MaterialTheme.shapes.extraSmall,
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = container,
                            unfocusedContainerColor = container,
                            errorContainerColor = container,
                            errorSupportingTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                )
                if (body != null) {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Spacing.s16),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.s24),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
                ) {
                    DialogTextButton(stringResource(R.string.action_cancel), true, onDismiss)
                    DialogTextButton(confirmText, confirm.isAvailable, onConfirm)
                }
                if (reason != null) {
                    Text(
                        text = reason.text(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.s12),
                    )
                }
            }
        }
    }
}
