package moe.nikableh.censorka.start

import android.content.Context
import android.icu.text.DisplayContext
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.GroupPosition
import moe.nikableh.censorka.ui.ImageThumbnail
import moe.nikableh.censorka.ui.ListRow
import moe.nikableh.censorka.ui.shape
import moe.nikableh.censorka.ui.start.DraftRow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val RowPadding = PaddingValues(horizontal = Spacing.s16, vertical = Spacing.s12)

/** `components.draftRow`. The row opens the draft, except a damaged one. TalkBack offers the delete that others swipe for. */
@Composable
fun DraftListRow(
    draft: DraftRow,
    now: Long,
    position: GroupPosition,
    enabled: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = position.shape(),
    thumbnail: ImageBitmap? = null,
) {
    val delete =
        CustomAccessibilityAction(stringResource(R.string.start_delete_draft)) {
            onDelete()
            true
        }
    val actions = if (enabled) listOf(delete) else emptyList()
    when (draft) {
        is DraftRow.Restorable -> {
            val layers = pluralStringResource(R.plurals.start_draft_layers, draft.layerCount, draft.layerCount)
            ListRow(
                title = savedTime(LocalContext.current, draft.savedAt, now),
                supporting = if (draft.takenHere) stringResource(R.string.start_draft_only_copy, layers) else layers,
                position = position,
                modifier = modifier,
                shape = shape,
                interactionModifier =
                    Modifier
                        .clickable(
                            enabled = enabled,
                            onClickLabel = stringResource(R.string.action_open),
                            onClick = onClick,
                        ).semantics { customActions = actions },
                padding = RowPadding,
                leading = { ImageThumbnail(thumbnail, size = ComponentSizes.imageThumbnailInDraftRow) },
            )
        }

        is DraftRow.Damaged -> {
            ListRow(
                title = stringResource(R.string.start_draft_damaged),
                supporting = stringResource(R.string.start_draft_damaged_detail),
                position = position,
                modifier = modifier,
                shape = shape,
                interactionModifier = Modifier.semantics(mergeDescendants = true) { customActions = actions },
                padding = RowPadding,
                leading = {
                    Box(modifier = Modifier.size(ComponentSizes.imageThumbnailInDraftRow), contentAlignment = Alignment.Center) {
                        LeadTile(icon = R.drawable.ic_warning, tint = MaterialTheme.colorScheme.error)
                    }
                },
            )
        }
    }
}

/** "Today, 22:14", "Yesterday, 18:02", then "Dec 5, 14:30", with the year when it is not this one. */
internal fun savedTime(
    context: Context,
    savedAt: Long,
    now: Long,
): String {
    val today = localDate(now)
    val day = localDate(savedAt)
    val words =
        RelativeDateTimeFormatter.getInstance(
            ULocale.getDefault(),
            null,
            RelativeDateTimeFormatter.Style.LONG,
            DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE,
        )
    val date =
        when (day) {
            today -> {
                words.format(RelativeDateTimeFormatter.Direction.THIS, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
            }

            today.minusDays(1) -> {
                words.format(RelativeDateTimeFormatter.Direction.LAST, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
            }

            else -> {
                val year = if (day.year == today.year) DateUtils.FORMAT_NO_YEAR else DateUtils.FORMAT_SHOW_YEAR
                DateUtils.formatDateTime(context, savedAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or year)
            }
        }
    // It follows the phone's 12 or 24 hour setting
    return words.combineDateAndTime(date, DateUtils.formatDateTime(context, savedAt, DateUtils.FORMAT_SHOW_TIME))
}

private fun localDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
