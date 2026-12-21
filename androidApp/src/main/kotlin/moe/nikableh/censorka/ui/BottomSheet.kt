package moe.nikableh.censorka.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.shadow.DropShadowPainter
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.SheetShadow
import moe.nikableh.censorka.theme.Spacing

/**
 * `components.sheet` without its content. The scrim is transparent, so the image behind stays true to colour. With no
 * image behind, [dimBehind] uses the dialogs' scrim, so the screen behind does not look as if it takes taps.
 *
 * With [closesByHandleOnly] a drag on the content never moves the sheet, so a finger that misses a slider does not close
 * it. The handle, a tap outside and Back still do.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CensorkaBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dimBehind: Boolean = false,
    closesByHandleOnly: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val handlePosition = remember { HandlePosition() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier.sheetShadow(sheetState, handlePosition),
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = if (dimBehind) CensorkaTheme.colors.scrim else Color.Transparent,
        tonalElevation = Elevations.none,
        dragHandle = { SheetHandle(Modifier.onGloballyPositioned(handlePosition::update)) },
        content = {
            if (closesByHandleOnly) {
                Column(
                    modifier =
                        Modifier
                            .nestedScroll(KeepScrollFromSheet)
                            .draggable(rememberDraggableState {}, Orientation.Vertical),
                    content = content,
                )
            } else {
                content()
            }
        },
    )
}

/**
 * Takes what a scroll in the content has left over when it reaches its top, which would drag the sheet down. Material's
 * `sheetGesturesEnabled` would also turn off the handle's drag and its close action for TalkBack.
 */
private object KeepScrollFromSheet : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = Offset(0f, available.y.coerceAtLeast(0f))

    override suspend fun onPostFling(
        consumed: Velocity,
        available: Velocity,
    ): Velocity = Velocity(0f, available.y.coerceAtLeast(0f))
}

/**
 * Where the handle is drawn in the window. The back gesture shrinks the sheet, and Material keeps that scale to itself,
 * but the handle shrinks with it and sits at the sheet's top edge.
 */
@Stable
private class HandlePosition {
    var top by mutableFloatStateOf(0f)
        private set
    var scale by mutableFloatStateOf(1f)
        private set
    var windowHeight by mutableIntStateOf(0)
        private set

    fun update(handle: LayoutCoordinates) {
        val start = handle.localToWindow(Offset.Zero)
        val end = handle.localToWindow(Offset(handle.size.width.toFloat(), 0f))
        top = start.y
        windowHeight = handle.findRootCoordinates().size.height
        scale = (end.x - start.x) / handle.size.width
    }
}

/**
 * `elevation.sheet`. Material moves and scales the sheet inside the modifier it is given, so the shadow follows both
 * itself. It moves one cached painter, because `Modifier.dropShadow` would build a new one on every frame of a drag.
 */
@OptIn(ExperimentalMaterial3Api::class)
private fun Modifier.sheetShadow(
    sheetState: SheetState,
    handle: HandlePosition,
): Modifier =
    drawWithCache {
        val painter = DropShadowPainter(SheetShape, Shadow(radius = SheetShadow.blur, color = SheetShadow.color))
        onDrawBehind {
            val shrunk = handle.scale < SHRUNK_SCALE
            val sheetTop = if (shrunk) handle.top else sheetState.requireOffset()
            // A sheet still below the screen would cast its shadow over the bottom edge
            val alpha = ((handle.windowHeight - sheetTop) / SheetShadow.blur.toPx()).coerceIn(0f, 1f)
            val shadowTop = sheetTop + SheetShadow.offsetY.toPx()
            withTransform({
                translate(top = shadowTop)
                if (shrunk) scale(scaleX = handle.scale, scaleY = 1f)
            }) {
                with(painter) { draw(size, alpha) }
            }
        }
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

/** Just under 1, so that rounding in the measured scale does not count as a back gesture. */
private const val SHRUNK_SCALE = 0.999f
