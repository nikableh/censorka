package moe.nikableh.censorka.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.then
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.editor.SheetTitle
import moe.nikableh.censorka.theme.Spacing

/** Frame 37 round the fields in [content], with Cancel and a Set that waits for [confirm]. */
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
    AppDialog(onDismiss = onDismiss, modifier = modifier) {
        SheetTitle(title)
        // A field's floating label adds about 8 dp above the border, so 12 dp here is the frames' 20 dp to the border
        Spacer(Modifier.height(Spacing.s12))
        content()
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = actionsGap),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
        ) {
            DialogTextButton(stringResource(R.string.action_cancel), onDismiss)
            DialogTextButton(stringResource(R.string.action_set), onConfirm, enabled = confirm.isAvailable)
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
