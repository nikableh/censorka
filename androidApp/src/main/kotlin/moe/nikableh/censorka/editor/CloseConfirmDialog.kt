package moe.nikableh.censorka.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.DialogScrim

/** Frame 36. Discard closes the image and deletes its autosaved draft. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloseConfirmDialog(
    layerCount: Int,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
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
                Text(text = stringResource(R.string.close_title), style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(
                    text =
                        if (layerCount > 0) {
                            pluralStringResource(R.plurals.close_body, layerCount, layerCount)
                        } else {
                            stringResource(R.string.close_body_empty)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.s16),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.s24),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s8, androidx.compose.ui.Alignment.End),
                ) {
                    DialogTextButton(stringResource(R.string.close_keep), MaterialTheme.colorScheme.primary, onDismiss)
                    DialogTextButton(stringResource(R.string.action_discard), MaterialTheme.colorScheme.error, onDiscard)
                }
            }
        }
    }
}

@Composable
private fun DialogTextButton(
    text: String,
    color: Color,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = Sizes.control),
        contentPadding = PaddingValues(horizontal = Spacing.s12),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLargeEmphasized, color = color)
    }
}
