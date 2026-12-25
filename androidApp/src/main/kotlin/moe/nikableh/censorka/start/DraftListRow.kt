package moe.nikableh.censorka.start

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
            val saved = savedAgo(draft.savedAt, now)
            ListRow(
                title = pluralStringResource(R.plurals.start_draft_layers, draft.layerCount, draft.layerCount),
                supporting = if (draft.takenHere) stringResource(R.string.start_draft_only_copy, saved) else saved,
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

/** "Now", "5 minutes ago", "Yesterday", then the date after a week. A clock set back since reads as now. */
internal fun savedAgo(
    savedAt: Long,
    now: Long,
): String {
    if (now - savedAt >= DateUtils.MINUTE_IN_MILLIS) {
        return DateUtils.getRelativeTimeSpanString(savedAt, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }
    // DateUtils would say "0 minutes ago"
    return RelativeDateTimeFormatter
        .getInstance(
            ULocale.getDefault(),
            null,
            RelativeDateTimeFormatter.Style.LONG,
            DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE,
        ).format(RelativeDateTimeFormatter.Direction.PLAIN, RelativeDateTimeFormatter.AbsoluteUnit.NOW)
}
