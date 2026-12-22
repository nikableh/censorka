package moe.nikableh.censorka.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import moe.nikableh.censorka.R
import moe.nikableh.censorka.editor.SheetTitle
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.AppDialog
import moe.nikableh.censorka.ui.DialogTextButton

/** Asks before a photo taken from Censorka goes, since the draft may hold the only copy. */
@Composable
fun DeletePhotoDialog(
    onDelete: () -> Unit,
    onKeep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppDialog(onDismiss = onKeep, modifier = modifier) {
        SheetTitle(stringResource(R.string.start_delete_photo_title))
        Text(
            text = stringResource(R.string.start_delete_photo_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.s16),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.s24),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
        ) {
            DialogTextButton(stringResource(R.string.action_keep_photo), onKeep)
            DialogTextButton(stringResource(R.string.action_delete), onDelete, destructive = true)
        }
    }
}
