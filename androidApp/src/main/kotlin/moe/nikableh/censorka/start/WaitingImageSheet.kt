package moe.nikableh.censorka.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import moe.nikableh.censorka.R
import moe.nikableh.censorka.editor.EditorBottomSheet
import moe.nikableh.censorka.editor.SheetTitle
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.start.DraftCard

private val SwapThumbnail = DpSize(ComponentSizes.exportThumbnailWidth, ComponentSizes.exportThumbnailHeight)

/**
 * `components.imageSwap`: a share or a photo from the camera app waiting beside a draft with unexported changes,
 * shown as the draft giving way to it. Keep draft continues the draft and keeps the image waiting for the return, and
 * Replace opens the image in its place. With no draft left only the image and Not now and Open remain. Swiping the
 * sheet away or back drops a share and asks before a photo goes. It hosts [snackbar], since a failed open leaves the
 * sheet up.
 */
@Composable
fun WaitingImageSheet(
    takenHere: Boolean,
    draft: DraftCard.Restore?,
    draftThumbnail: ImageBitmap?,
    waitingThumbnail: ImageBitmap?,
    snackbar: SnackbarHostState,
    onKeepDraftClick: () -> Unit,
    onOpenClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EditorBottomSheet(onDismiss = onDismiss, modifier = modifier, snackbar = snackbar, dimBehind = true) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s16)) {
                if (draft != null) {
                    ImageThumbnail(draftThumbnail, Modifier.alpha(ComponentSizes.REPLACED_IMAGE_ALPHA), SwapThumbnail)
                    Icon(
                        painterResource(R.drawable.ic_arrow_forward),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(IconSizes.large),
                    )
                }
                ImageThumbnail(waitingThumbnail, size = SwapThumbnail)
            }
            SheetTitle(
                text =
                    stringResource(
                        when {
                            draft != null -> R.string.start_replace_title
                            takenHere -> R.string.start_photo_title
                            else -> R.string.start_shared_title
                        },
                    ),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.s16),
            )
            if (draft != null) {
                Text(
                    text = pluralStringResource(R.plurals.start_replace_unexported, draft.layerCount, draft.layerCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = Spacing.s4),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.s20),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
            ) {
                CardOutlinedButton(
                    text = stringResource(if (draft != null) R.string.action_keep_draft else R.string.action_not_now),
                    onClick = if (draft != null) onKeepDraftClick else onDismiss,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = onOpenClick, modifier = Modifier.weight(1f).heightIn(min = Sizes.control)) {
                    ButtonLabel(stringResource(if (draft != null) R.string.action_replace else R.string.action_open))
                }
            }
        }
    }
}
