package moe.nikableh.censorka.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.Spacing

/** `components.sheet` without its content. [scrimColor] is transparent where the image behind has to stay true to colour. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CensorkaBottomSheet(
    onDismiss: () -> Unit,
    scrimColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = scrimColor,
        tonalElevation = Elevations.none,
        dragHandle = { SheetHandle() },
        content = content,
    )
}

/** `components.sheet.handle`. */
@Composable
private fun SheetHandle(modifier: Modifier = Modifier) {
    // The sheet closes on a tap here, and Material reads this label for it
    val close = stringResource(R.string.action_close)
    Box(
        modifier =
            modifier
                .padding(vertical = Spacing.s12)
                .size(width = ComponentSizes.sheetHandleWidth, height = ComponentSizes.sheetHandleHeight)
                .background(MaterialTheme.colorScheme.outline, CircleShape)
                .semantics { contentDescription = close },
    )
}

private val SheetShape = RoundedCornerShape(topStart = Radii.extraLargeIncreased, topEnd = Radii.extraLargeIncreased)
