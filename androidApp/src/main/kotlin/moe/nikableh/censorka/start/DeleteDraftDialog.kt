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
import moe.nikableh.censorka.ui.start.DeleteSubject

/** Asks before a draft, or a photo that did not open, is deleted. Neither can be brought back. */
@Composable
fun DeleteDraftDialog(
    subject: DeleteSubject,
    onDelete: () -> Unit,
    onKeep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val photo = subject == DeleteSubject.Photo
    val body =
        when (subject) {
            DeleteSubject.Draft -> R.string.start_delete_draft_body
            DeleteSubject.Photo -> R.string.start_delete_photo_body
            DeleteSubject.DamagedDraft -> R.string.start_delete_damaged_body
        }
    AppDialog(onDismiss = onKeep, modifier = modifier) {
        SheetTitle(stringResource(if (photo) R.string.start_delete_photo_title else R.string.start_delete_draft_title))
        Text(
            text = stringResource(body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.s16),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.s24),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
        ) {
            DialogTextButton(stringResource(if (photo) R.string.action_keep_photo else R.string.action_keep_draft), onKeep)
            DialogTextButton(stringResource(R.string.action_delete), onDelete, destructive = true)
        }
    }
}
