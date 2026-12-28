package moe.nikableh.censorka.export

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.editor.ValueLabel
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.DialogSwitchRow
import moe.nikableh.censorka.ui.DialogTextButton
import moe.nikableh.censorka.ui.LinkedNumberField
import moe.nikableh.censorka.ui.NumberDialogFrame
import moe.nikableh.censorka.ui.SizeFieldRow
import moe.nikableh.censorka.ui.export.ResizeEdit
import moe.nikableh.censorka.ui.text

data class ResizeActions(
    val onPercentType: (String) -> Unit = {},
    val onSideType: (SizeSide, String) -> Unit = { _, _ -> },
    val onKeepRatioChange: (Boolean) -> Unit = {},
    val onLimitChange: (Boolean) -> Unit = {},
    val onKilobytesType: (String) -> Unit = {},
    val onOriginalSizeClick: () -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/** The size of the copy, as a scale or in pixels, and the largest file it may take. No field has the focus at first, since there are three ways in. */
@Composable
fun ResizeDialog(
    edit: ResizeEdit,
    actions: ResizeActions,
    modifier: Modifier = Modifier,
) {
    val onDone = { if (edit.confirm.isAvailable) actions.onConfirm() }
    NumberDialogFrame(
        title = stringResource(R.string.export_resize),
        confirm = edit.confirm,
        onConfirm = actions.onConfirm,
        onDismiss = actions.onDismiss,
        modifier = modifier,
        actionsGap = Spacing.s16,
        leadingAction = { DialogTextButton(stringResource(R.string.resize_original), actions.onOriginalSizeClick) },
    ) {
        LinkedNumberField(
            text = edit.percent,
            typing = edit.typing == ResizeEdit.Typing.Percent,
            label = stringResource(R.string.resize_scale),
            suffix = stringResource(R.string.percent_suffix),
            hint = edit.percents.text(),
            refused = edit.percentRefused,
            digits = edit.percents.digits(),
            onType = actions.onPercentType,
            onDone = onDone,
            modifier = Modifier.fillMaxWidth(),
        )
        SizeFieldRow(
            fields = edit.sides,
            ranges = edit.sideRanges,
            refused = edit.sidesRefused,
            digits = edit.sideRanges.values.maxOf { it.digits() },
            onType = actions.onSideType,
            onDone = onDone,
            modifier = Modifier.padding(top = Spacing.s12),
            typing = edit.sides.typing.takeIf { edit.typing == ResizeEdit.Typing.Side },
        )
        DialogSwitchRow(
            text = stringResource(R.string.crop_size_keep_ratio),
            checked = edit.keepsRatio,
            onCheckedChange = actions.onKeepRatioChange,
            modifier = Modifier.padding(top = Spacing.s12),
        )
        DialogSwitchRow(
            text = stringResource(R.string.resize_limit),
            checked = edit.limited,
            onCheckedChange = actions.onLimitChange,
        )
        if (edit.limited) {
            LinkedNumberField(
                text = edit.kilobytes,
                typing = true,
                label = stringResource(R.string.resize_limit_field),
                suffix = stringResource(R.string.kilobytes_suffix),
                hint = if (edit.kilobytesRefused) edit.kilobyteRange.text() else stringResource(R.string.resize_limit_hint),
                refused = edit.kilobytesRefused,
                digits = edit.kilobyteRange.digits(),
                onType = actions.onKilobytesType,
                onDone = onDone,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        ValueLabel(
            label = stringResource(if (edit.limited) R.string.resize_result_at_most else R.string.preview_result),
            value = edit.size?.text(),
            modifier = Modifier.padding(top = Spacing.s12),
        )
    }
}

private fun IntRange.digits(): Int = "$last".length
