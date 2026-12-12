package moe.nikableh.censorka.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import moe.nikableh.censorka.R
import moe.nikableh.censorka.data.export.ALBUM_FOLDER
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.editor.SheetHandle
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.DialogScrim
import moe.nikableh.censorka.ui.RadioRow
import moe.nikableh.censorka.ui.export.ExportDialog

/**
 * Frame 24, a bottom sheet over a scrim. Picking an available option applies it for this image and closes the sheet.
 * An unavailable one draws greyed with its reason underneath.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveToSheet(
    dialog: ExportDialog.SaveTo,
    sourceMimeType: String?,
    onSelect: (SaveTarget) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = Radii.extraLargeIncreased, topEnd = Radii.extraLargeIncreased),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = CensorkaTheme.colors.scrim,
        tonalElevation = Elevations.none,
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = Spacing.s20, end = Spacing.s20, bottom = Sizes.bottomInset),
        ) {
            Text(
                text = stringResource(R.string.settings_save_to),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = Spacing.s4).semantics { heading() },
            )
            Text(
                text = stringResource(R.string.export_save_to_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.s4, end = Spacing.s4, top = Spacing.s4),
            )
            Column(modifier = Modifier.padding(top = Spacing.s8).selectableGroup()) {
                dialog.options.forEach { option ->
                    val availability = option.availability
                    RadioRow(
                        label = option.target.label(),
                        supporting =
                            when {
                                availability is Availability.Unavailable -> {
                                    availability.reason.exportText(sourceMimeType)
                                }

                                option.target == SaveTarget.Overwrite -> {
                                    stringResource(R.string.settings_save_overwrite_supporting)
                                }

                                else -> {
                                    option.folder ?: stringResource(R.string.export_folder_unknown, ALBUM_FOLDER)
                                }
                            },
                        selected = option.target == dialog.selected,
                        enabled = availability.isAvailable,
                        onClick = { onSelect(option.target) },
                    )
                }
            }
        }
    }
}

/** Frame 25. Android's own consent dialog may follow for a file Censorka did not create. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverwriteConfirmDialog(
    fileName: String?,
    onConfirm: () -> Unit,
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
            Column(
                modifier = Modifier.padding(start = Spacing.s24, top = Spacing.s24, end = Spacing.s24, bottom = Spacing.s20),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(IconSizes.large),
                )
                Text(
                    text = stringResource(R.string.overwrite_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = Spacing.s16).semantics { heading() },
                )
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.s16),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s10),
                ) {
                    Text(
                        text = overwriteBody(fileName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.overwrite_consent),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.s24),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
                ) {
                    DialogTextButton(stringResource(R.string.action_cancel), MaterialTheme.colorScheme.primary, onDismiss)
                    DialogTextButton(stringResource(R.string.export_overwrite), MaterialTheme.colorScheme.error, onConfirm)
                }
            }
        }
    }
}

/** The file name sits in mono and the main ink, as frame 25 sets it. */
@Composable
private fun overwriteBody(fileName: String?): AnnotatedString {
    if (fileName == null) return AnnotatedString(stringResource(R.string.overwrite_body_unknown))
    val text = stringResource(R.string.overwrite_body, fileName)
    val start = text.indexOf(fileName)
    val mono = CensorkaTheme.extras.monoMedium
    return buildAnnotatedString {
        if (start < 0) {
            append(text)
        } else {
            append(text.substring(0, start))
            withStyle(SpanStyle(fontFamily = mono.fontFamily, color = MaterialTheme.colorScheme.onSurface)) { append(fileName) }
            append(text.substring(start + fileName.length))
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
