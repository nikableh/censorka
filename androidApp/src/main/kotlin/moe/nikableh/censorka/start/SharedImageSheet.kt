package moe.nikableh.censorka.start

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import moe.nikableh.censorka.R
import moe.nikableh.censorka.editor.EditorBottomSheet
import moe.nikableh.censorka.editor.SheetTitle
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.GroupPosition
import moe.nikableh.censorka.ui.ListRow
import moe.nikableh.censorka.ui.TrailingIcon
import moe.nikableh.censorka.ui.start.DraftCard

/**
 * A share waiting beside a draft with unexported changes: continue the draft, which keeps the share waiting for the
 * return, or open the share, which discards the draft. With no draft to continue only the share's row is left.
 * Swiping the sheet away or back drops the share. It hosts [snackbar], since a failed open leaves the sheet up.
 */
@Composable
fun SharedImageSheet(
    draft: DraftCard.Restore?,
    draftThumbnail: ImageBitmap?,
    sharedThumbnail: ImageBitmap?,
    snackbar: SnackbarHostState,
    onContinueClick: () -> Unit,
    onOpenClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EditorBottomSheet(onDismiss = onDismiss, modifier = modifier, snackbar = snackbar, dimBehind = true) {
        SheetTitle(stringResource(if (draft != null) R.string.start_share_choice_title else R.string.start_shared_title))
        Column(modifier = Modifier.padding(top = Spacing.s16), verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
            if (draft != null) {
                ChoiceRow(
                    thumbnail = draftThumbnail,
                    title = stringResource(R.string.start_restore_title),
                    supporting = pluralStringResource(R.plurals.start_restore_layers, draft.layerCount, draft.layerCount),
                    position = GroupPosition.First,
                    onClick = onContinueClick,
                )
            }
            ChoiceRow(
                thumbnail = sharedThumbnail,
                title = stringResource(R.string.start_share_open),
                supporting = if (draft != null) stringResource(R.string.start_share_discards) else null,
                position = if (draft != null) GroupPosition.Last else GroupPosition.Single,
                onClick = onOpenClick,
            )
        }
    }
}

@Composable
private fun ChoiceRow(
    thumbnail: ImageBitmap?,
    title: String,
    supporting: String?,
    position: GroupPosition,
    onClick: () -> Unit,
) {
    ListRow(
        title = title,
        position = position,
        supporting = supporting,
        titleStyle = MaterialTheme.typography.titleMedium,
        leading = { ImageThumbnail(thumbnail) },
        interactionModifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    ) {
        TrailingIcon(R.drawable.ic_chevron_right)
    }
}
