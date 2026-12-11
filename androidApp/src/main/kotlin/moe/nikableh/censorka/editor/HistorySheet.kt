package moe.nikableh.censorka.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.HistoryRow
import moe.nikableh.censorka.ui.editor.HistoryState
import moe.nikableh.censorka.ui.editor.StepPosition

/** Frame 31. Newest step on top. Tapping a step goes back to it, and the steps above it grey out until the next edit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorySheet(
    history: HistoryState,
    onStepClick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = Radii.extraLargeIncreased, topEnd = Radii.extraLargeIncreased),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = Color.Transparent,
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
                text = stringResource(R.string.history_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.history_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.s4),
            )
            Column(
                modifier = Modifier.padding(top = Spacing.s16),
                verticalArrangement = Arrangement.spacedBy(Spacing.s4),
            ) {
                history.rows.forEach { row -> HistoryStepRow(row = row, onClick = { onStepClick(row.index) }) }
            }
        }
    }
}

/** `components.sheet.handle`. */
@Composable
fun SheetHandle(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .padding(vertical = Spacing.s12)
                .size(width = ComponentSizes.sheetHandleWidth, height = ComponentSizes.sheetHandleHeight)
                .background(MaterialTheme.colorScheme.outline, CircleShape),
    )
}

@Composable
private fun HistoryStepRow(
    row: HistoryRow,
    onClick: () -> Unit,
) {
    val text = row.text()
    val current = row.position == StepPosition.Current
    val muted = CensorkaTheme.colors.onSurfaceMuted
    val content =
        when (row.position) {
            StepPosition.Current -> MaterialTheme.colorScheme.onSecondaryContainer
            StepPosition.Undone -> muted
            StepPosition.Done -> MaterialTheme.colorScheme.onSurface
        }
    val detailColor =
        when (row.position) {
            StepPosition.Current -> MaterialTheme.colorScheme.onSecondaryContainer
            StepPosition.Undone -> muted
            StepPosition.Done -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(Sizes.row).semantics { selected = current },
        shape = MaterialTheme.shapes.large,
        color = if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = content,
        border = if (current) BorderStroke(Strokes.regular, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s16),
        ) {
            Icon(painterResource(row.label.icon()), contentDescription = null, modifier = Modifier.size(IconSizes.medium))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = text.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                if (text.detail.isNotEmpty()) {
                    Text(text = text.detail, style = CensorkaTheme.extras.bodyCompact, color = detailColor, maxLines = 1)
                }
            }
            when (row.position) {
                StepPosition.Current -> Text(text = stringResource(R.string.history_now), style = MaterialTheme.typography.labelSmall)
                StepPosition.Undone -> Text(text = stringResource(R.string.history_undone), style = MaterialTheme.typography.bodySmall)
                StepPosition.Done -> Unit
            }
        }
    }
}
