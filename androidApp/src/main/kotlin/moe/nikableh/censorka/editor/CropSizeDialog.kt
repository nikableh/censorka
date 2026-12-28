package moe.nikableh.censorka.editor

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.DialogSwitchRow
import moe.nikableh.censorka.ui.NumberDialogFrame
import moe.nikableh.censorka.ui.SizeFieldRow
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.rememberOpeningFocus
import kotlin.math.max

/** Typed from the size under crop's title. */
@Composable
fun CropSizeDialog(
    dialog: EditorDialog.CropSize,
    onType: (SizeSide, String) -> Unit,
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
        val image = dialog.edit.orientedSize
        SizeFieldRow(
            fields = dialog.fields,
            ranges = dialog.ranges,
            refused = dialog.refused,
            digits = "${max(image.width, image.height)}".length,
            onType = onType,
            onDone = { if (dialog.confirm.isAvailable) onConfirm() },
            widthModifier = Modifier.focusRequester(rememberOpeningFocus()),
        )
        DialogSwitchRow(
            text = stringResource(R.string.crop_size_keep_ratio),
            checked = dialog.ratio != null,
            onCheckedChange = onKeepRatioChange,
            modifier = Modifier.padding(top = Spacing.s12),
        )
    }
}
