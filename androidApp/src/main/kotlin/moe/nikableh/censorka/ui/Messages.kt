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
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import moe.nikableh.censorka.R
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Spacing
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
        MessageKey.DraftsDeleted -> args.first().toInt().let { pluralStringResource(R.plurals.message_drafts_deleted, it, it) }
        MessageKey.DraftNotSaved -> stringResource(R.string.message_draft_not_saved)
        MessageKey.ImageNotOpened -> stringResource(R.string.message_image_not_opened)
        MessageKey.PhotoNotOpened -> stringResource(R.string.message_photo_not_opened)
        MessageKey.ImageNotSupported -> stringResource(R.string.message_image_not_supported)
        MessageKey.SavedTo -> stringResource(R.string.message_saved_to, *args.toTypedArray())
        MessageKey.SaveFailed -> stringResource(R.string.message_save_failed)
        MessageKey.ShareFailed -> stringResource(R.string.message_share_failed)
        MessageKey.CopyFailed -> stringResource(R.string.message_copy_failed)
        MessageKey.NothingToOpen -> stringResource(R.string.message_nothing_to_open)
        MessageKey.TextLocked -> stringResource(R.string.message_text_locked)
        MessageKey.TextFull -> stringResource(R.string.message_text_full)
        MessageKey.FontGone -> stringResource(R.string.fonts_gone_notice, args.first())
        MessageKey.NotAFont -> stringResource(R.string.message_not_a_font)
        MessageKey.FontNotDrawable -> stringResource(R.string.message_font_not_drawable)
        MessageKey.FontNotCopied -> stringResource(R.string.message_font_not_copied)
        MessageKey.FontNotRemoved -> stringResource(R.string.message_font_not_removed)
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
            UnavailableReason.LayerAtMinimumSize -> R.string.reason_layer_at_minimum_size
            UnavailableReason.OutlineTooTight -> R.string.reason_outline_too_tight
            UnavailableReason.LayerHasNoArea -> R.string.reason_layer_has_no_area
            UnavailableReason.LayerOutOfRange -> R.string.reason_layer_out_of_range
            UnavailableReason.LayerIsNotAStroke -> R.string.reason_layer_is_not_a_stroke
            UnavailableReason.LayerIsAnImage -> R.string.reason_layer_is_an_image
            UnavailableReason.ImagesDoNotMerge -> R.string.reason_images_do_not_merge
            UnavailableReason.LayerIsAText -> R.string.reason_layer_is_a_text
            UnavailableReason.TextDoesNotMerge -> R.string.reason_text_does_not_merge
            UnavailableReason.OnlyStrokesErase -> R.string.reason_only_strokes_erase
            UnavailableReason.NoLayersToDelete -> R.string.reason_no_layers_to_delete
            UnavailableReason.LayerLocked -> R.string.reason_layer_locked
            UnavailableReason.TransformLocked -> R.string.reason_transform_locked
            UnavailableReason.NothingToReset -> R.string.reason_nothing_to_reset
            UnavailableReason.LayerHidden -> R.string.reason_layer_hidden
            UnavailableReason.RulerAngleInvalid -> R.string.reason_ruler_angle_invalid
            UnavailableReason.PixelsOutOfRange -> R.string.reason_pixels_out_of_range
            UnavailableReason.MatchAnglePointsTooClose -> R.string.reason_match_angle_too_close
            UnavailableReason.ColourHexInvalid -> R.string.reason_colour_hex_invalid
            UnavailableReason.ImageOpening -> R.string.reason_image_opening
            UnavailableReason.CameraNotOpened -> R.string.reason_camera_not_opened
            UnavailableReason.ClipboardHasNoImage -> R.string.message_clipboard_has_no_image
            UnavailableReason.LayerNameTooLong -> R.string.reason_layer_name_too_long
            UnavailableReason.CropOpen -> R.string.reason_crop_open
            UnavailableReason.TypingOpen -> R.string.reason_typing_open
            UnavailableReason.ExportRunning -> R.string.reason_export_running
            UnavailableReason.NoMetadata -> R.string.reason_no_metadata
            UnavailableReason.OnlyJpegKeepsHdr -> R.string.reason_only_jpeg_keeps_hdr
            UnavailableReason.NoCornerMarked -> R.string.reason_no_corner_marked
            UnavailableReason.PolygonAtMinimumCorners -> R.string.reason_polygon_min_corners
            UnavailableReason.LayerStillEmpty -> R.string.reason_layer_still_empty
            UnavailableReason.NoLayerBelow -> R.string.reason_no_layer_below
            UnavailableReason.LayerBelowHidden -> R.string.reason_layer_below_hidden
            UnavailableReason.LayerBelowLocked -> R.string.reason_layer_below_locked
            UnavailableReason.NoStrengthThere -> R.string.reason_no_strength_there
            UnavailableReason.NoStrengthOnImage -> R.string.reason_no_strength_on_image
        },
    )

/**
 * Shows [message] once and calls [onConsume] when it has gone. Sticky messages wait for a dismiss. A tap on the
 * message's action calls [onAction] instead of [onConsume], because the action clears the message itself and a second
 * call would count a message still waiting as shown. When only the [UserMessage.args] change, such as a count, the
 * snackbar stays, takes the new text and shows for its full time again.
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
    val timeout = message?.timeout()
    val visuals =
        remember(message?.copy(args = emptyList())) {
            text?.let { MessageVisuals(it, actionLabel, timeout == null, counts = message.key == MessageKey.DraftsDeleted) }
        }
    LaunchedEffect(visuals) {
        if (visuals == null) return@LaunchedEffect
        if (hostState.showSnackbar(visuals) == SnackbarResult.ActionPerformed) currentOnAction() else currentOnConsume()
    }
    LaunchedEffect(visuals, message) {
        if (visuals == null || text == null) return@LaunchedEffect
        visuals.message = text
        delay(timeout ?: return@LaunchedEffect)
        hostState.currentSnackbarData?.takeIf { it.visuals === visuals }?.dismiss()
    }
}

/** What the snackbar shows. It has no time of its own, since Material would not start that again for a new text. */
private class MessageVisuals(
    text: String,
    override val actionLabel: String?,
    override val withDismissAction: Boolean,
    val counts: Boolean,
) : SnackbarVisuals {
    override var message by mutableStateOf(text)
    override val duration = SnackbarDuration.Indefinite
}

/** Material's times for a short and a long snackbar, longer if the accessibility settings ask for it. Null for a sticky message. */
@Composable
private fun UserMessage.timeout(): Long? {
    if (kind == MessageKind.Sticky) return null
    val millis = if (action == MessageAction.Undo) LONG_MILLIS else SHORT_MILLIS
    val accessibility = LocalAccessibilityManager.current ?: return millis
    val hasAction = action != null
    return accessibility.calculateRecommendedTimeoutMillis(millis, containsIcons = true, containsText = true, containsControls = hasAction)
}

private const val SHORT_MILLIS = 4_000L
private const val LONG_MILLIS = 10_000L

@Composable
private fun MessageAction.label(): String =
    when (this) {
        MessageAction.Open -> stringResource(R.string.action_open)
        MessageAction.TryAgain -> stringResource(R.string.action_try_again)
        MessageAction.Undo -> stringResource(R.string.editor_undo)
    }

/**
 * Where a message and the reason a button refuses stand over a screen's buttons. The message is 12 dp above the buttons,
 * and the reason 12 dp above whichever of the two is on top. With [pinned] false the buttons scroll with the page, so
 * the message is at the bottom and the reason keeps its 12 dp.
 */
@Stable
class OverButtons(
    private val density: Density,
    private val pinned: Boolean,
) {
    var buttonsHeight by mutableIntStateOf(0)

    /** The message host's height, which is [messageOffset] alone while no message shows. */
    var messageHeight by mutableIntStateOf(0)

    val messageOffset: Dp
        get() = if (pinned) with(density) { buttonsHeight.toDp() } + Spacing.s12 else Spacing.s0

    val toastGap: Dp
        get() {
            val message = with(density) { messageHeight.toDp() } - messageOffset
            return if (!pinned || message <= Spacing.s0) Spacing.s12 else Spacing.s12 + message + Spacing.s12
        }
}

@Composable
fun rememberOverButtons(pinned: Boolean = true): OverButtons {
    val density = LocalDensity.current
    return remember(density, pinned) { OverButtons(density, pinned) }
}

/**
 * `components.snackbar`, 20 dp from the sides and 100 dp from the bottom, which clears the toolbar. The start screen and Export put
 * it over their buttons. Built from the content overload, because the SnackbarData one adds its own 12 dp margin.
 */
@Composable
fun MessageHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    bottomOffset: Dp = Layout.snackbarBottomOffset,
    sideMargin: Dp = Layout.pageMargin,
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.padding(start = sideMargin, end = sideMargin, bottom = bottomOffset),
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
            val visuals = data.visuals
            if (visuals is MessageVisuals && visuals.counts) CountText(visuals.message) else Text(text = visuals.message)
        }
    }
}
