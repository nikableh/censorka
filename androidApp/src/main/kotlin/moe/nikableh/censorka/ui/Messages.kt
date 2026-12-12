package moe.nikableh.censorka.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.R
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage

@Composable
fun UserMessage.text(): String =
    when (key) {
        MessageKey.SettingsNotSaved -> stringResource(R.string.message_settings_not_saved)
        MessageKey.CommitCopied -> stringResource(R.string.message_commit_copied, *args.toTypedArray())
        MessageKey.DraftNotDeleted -> stringResource(R.string.message_draft_not_deleted)
        MessageKey.DraftNotSaved -> stringResource(R.string.message_draft_not_saved)
        MessageKey.ImageNotOpened -> stringResource(R.string.message_image_not_opened)
        MessageKey.ImageNotSupported -> stringResource(R.string.message_image_not_supported)
        MessageKey.SharedImageNotOpened -> stringResource(R.string.message_shared_image_not_opened)
        MessageKey.TemplateNotSaved -> stringResource(R.string.message_template_not_saved)
        MessageKey.TemplateNotRenamed -> stringResource(R.string.message_template_not_renamed)
        MessageKey.TemplateNotDeleted -> stringResource(R.string.message_template_not_deleted)
        MessageKey.TemplateDeleted -> stringResource(R.string.message_template_deleted, *args.toTypedArray())
        MessageKey.TemplateNotRestored -> stringResource(R.string.message_template_not_restored)
        MessageKey.SavedTo -> stringResource(R.string.message_saved_to, *args.toTypedArray())
        MessageKey.SavedNextToOriginal -> stringResource(R.string.message_saved_next_to_original, *args.toTypedArray())
        MessageKey.SavedOverOriginal -> stringResource(R.string.message_saved_over_original, *args.toTypedArray())
        MessageKey.SavedToAlbumInstead -> stringResource(R.string.message_saved_to_album_instead, *args.toTypedArray())
        MessageKey.SaveFailed -> stringResource(R.string.message_save_failed)
        MessageKey.ShareFailed -> stringResource(R.string.message_share_failed)
        MessageKey.CopyFailed -> stringResource(R.string.message_copy_failed)
        MessageKey.OverwriteNotAllowed -> stringResource(R.string.message_overwrite_not_allowed)
        MessageKey.NothingToOpen -> stringResource(R.string.message_nothing_to_open)
        MessageKey.CrashReportNotDeleted -> stringResource(R.string.message_crash_report_not_deleted)
    }.let { text -> reason?.let { "$text ${it.text()}" } ?: text }

/** The sentence after a failed export message, frame 30. */
@Composable
fun ExportFailure.text(): String =
    stringResource(
        when (this) {
            ExportFailure.NotEnoughMemory -> R.string.failure_not_enough_memory
            ExportFailure.SourceUnreadable -> R.string.failure_source_unreadable
            ExportFailure.StorageFull -> R.string.failure_storage_full
            ExportFailure.NoWriteAccess -> R.string.failure_no_write_access
            ExportFailure.SourceGone -> R.string.failure_source_gone
            ExportFailure.OriginalIncomplete -> R.string.failure_original_incomplete
            ExportFailure.WriteFailed -> R.string.failure_write_failed
        },
    )

/** The reason an action is refused, shown in a tooltip or under the control. */
@Composable
fun UnavailableReason.text(): String =
    stringResource(
        when (this) {
            UnavailableReason.NothingToUndo -> R.string.reason_nothing_to_undo
            UnavailableReason.NothingToRedo -> R.string.reason_nothing_to_redo
            UnavailableReason.TemplateSizeMismatch -> R.string.reason_template_size_mismatch
            UnavailableReason.TemplateNameEmpty -> R.string.reason_template_name_empty
            UnavailableReason.TemplateHasNoLayers -> R.string.reason_template_has_no_layers
            UnavailableReason.LayerAtMinimumSize -> R.string.reason_layer_at_minimum_size
            UnavailableReason.OutlineTooTight -> R.string.reason_outline_too_tight
            UnavailableReason.LayerHasNoArea -> R.string.reason_layer_has_no_area
            UnavailableReason.LayerOutOfRange -> R.string.reason_layer_out_of_range
            UnavailableReason.LayerIsNotAStroke -> R.string.reason_layer_is_not_a_stroke
            UnavailableReason.StrokeHasNoDirection -> R.string.reason_stroke_has_no_direction
            UnavailableReason.NoSelection -> R.string.reason_no_selection
            UnavailableReason.NoLayersChecked -> R.string.reason_no_layers_checked
            UnavailableReason.LayerLocked -> R.string.reason_layer_locked
            UnavailableReason.RulerAngleInvalid -> R.string.reason_ruler_angle_invalid
            UnavailableReason.MatchAnglePointsTooClose -> R.string.reason_match_angle_too_close
            UnavailableReason.ColourHexInvalid -> R.string.reason_colour_hex_invalid
            UnavailableReason.ImageOpening -> R.string.reason_image_opening
            UnavailableReason.LayerNameTooLong -> R.string.reason_layer_name_too_long
            UnavailableReason.TemplateNameTooLong -> R.string.reason_template_name_too_long
            UnavailableReason.CropOpen -> R.string.reason_crop_open
            UnavailableReason.OverwriteFormatNotWritable -> R.string.reason_overwrite_format
            UnavailableReason.OverwriteNoSource -> R.string.reason_overwrite_no_source
            UnavailableReason.OverwriteNoAccess -> R.string.reason_overwrite_no_access
            UnavailableReason.ExportRunning -> R.string.reason_export_running
        },
    )

/**
 * Shows [message] once and calls [onConsume] when it has gone. Sticky messages wait for a dismiss. A tap on the
 * message's action calls [onAction] instead of [onConsume], because the action clears the message itself and a second
 * call would count a message still waiting as shown.
 */
@Composable
fun MessageEffect(
    message: UserMessage?,
    hostState: SnackbarHostState,
    onConsume: () -> Unit,
    onAction: () -> Unit = {},
) {
    val text = message?.text()
    val actionLabel = message?.action?.label()
    val currentOnConsume by rememberUpdatedState(onConsume)
    val currentOnAction by rememberUpdatedState(onAction)
    LaunchedEffect(message) {
        if (message == null || text == null) return@LaunchedEffect
        val sticky = message.kind == MessageKind.Sticky
        val result =
            hostState.showSnackbar(
                message = text,
                actionLabel = actionLabel,
                withDismissAction = sticky,
                duration = if (sticky) SnackbarDuration.Indefinite else SnackbarDuration.Short,
            )
        if (result == SnackbarResult.ActionPerformed) currentOnAction() else currentOnConsume()
    }
}

@Composable
private fun MessageAction.label(): String =
    when (this) {
        MessageAction.Undo -> stringResource(R.string.editor_undo)
        MessageAction.Open -> stringResource(R.string.action_open)
    }

/**
 * `components.snackbar`, 20 dp from the sides and 100 dp from the bottom, which clears the toolbar. Built from the
 * content overload, because the SnackbarData one adds its own 12 dp margin.
 */
@Composable
fun MessageHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    bottomOffset: Dp = Layout.snackbarBottomOffset,
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.padding(start = Layout.pageMargin, end = Layout.pageMargin, bottom = bottomOffset),
    ) { data ->
        Snackbar(
            shape = MaterialTheme.shapes.small,
            action =
                data.visuals.actionLabel?.let { label ->
                    {
                        TextButton(
                            onClick = data::performAction,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary),
                        ) {
                            Text(text = label, style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }
                },
            dismissAction =
                if (data.visuals.withDismissAction) {
                    {
                        IconButton(onClick = data::dismiss) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = stringResource(R.string.action_dismiss),
                                modifier = Modifier.size(IconSizes.large),
                            )
                        }
                    }
                } else {
                    null
                },
        ) {
            Text(text = data.visuals.message)
        }
    }
}
