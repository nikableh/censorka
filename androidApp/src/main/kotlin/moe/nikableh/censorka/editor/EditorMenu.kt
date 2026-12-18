package moe.nikableh.censorka.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupProperties
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.OneOffSizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes

/**
 * `components.menu`, placed like Material's dropdown menu: below its anchor, or above it when it does not fit with the
 * 48 dp margin. Without a [width] it is at least `components.menu` wide and grows with its longest item, as Russian
 * Reset ruler needs.
 *
 * Material's own `DropdownMenu` fades its surface through an alpha layer the size of the surface, which cuts the
 * shadow off at the surface's rectangle while it opens and closes. Here the faded layer holds the surface with
 * [OneOffSizes.menuShadowRoom] of room on each side, so the shadow fades with the menu.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditorMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    offset: DpOffset = DpOffset.Zero,
    content: @Composable ColumnScope.() -> Unit,
) {
    val room = OneOffSizes.menuShadowRoom
    val roomPx = with(LocalDensity.current) { room.roundToPx() }
    val material = MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below, offset)
    val position = remember(material, roomPx) { RoomPosition(material, roomPx) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismiss,
        popupPositionProvider = position,
        // The room may reach past the screen edge, where it is clear, while the menu itself stays inside
        properties = PopupProperties(focusable = true, clippingEnabled = false),
    ) {
        Box(
            modifier
                .pointerInput(roomPx) {
                    // The room is outside the menu to the eye, so a press there closes it like one outside the popup
                    awaitEachGesture {
                        val at = awaitFirstDown(requireUnconsumed = false).position
                        val inside =
                            at.x in roomPx.toFloat()..(size.width - roomPx).toFloat() &&
                                at.y in roomPx.toFloat()..(size.height - roomPx).toFloat()
                        if (!inside) currentOnDismiss()
                    }
                }.padding(room),
        ) {
            Surface(
                shape = MaterialTheme.shapes.largeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shadowElevation = Elevations.level4,
                border =
                    if (CensorkaTheme.colors.isDark) {
                        null
                    } else {
                        BorderStroke(
                            Strokes.hairline,
                            MaterialTheme.colorScheme.outlineVariant,
                        )
                    },
            ) {
                Column(
                    modifier =
                        Modifier
                            .then(if (width != null) Modifier.width(width) else Modifier.widthIn(min = ComponentSizes.menuWidth))
                            .padding(Spacing.s8)
                            .width(IntrinsicSize.Max)
                            .verticalScroll(rememberScrollState()),
                    content = content,
                )
            }
        }
    }
}

/** Places the menu where Material would place it without the room, then moves the popup out by the room. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class RoomPosition(
    private val material: DropdownMenuPopupPositionProvider,
    private val room: Int,
) : DropdownMenuPopupPositionProvider {
    override val transformOrigin: TransformOrigin get() = material.transformOrigin

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val menu = IntSize(popupContentSize.width - 2 * room, popupContentSize.height - 2 * room)
        return material.calculatePosition(anchorBounds, windowSize, layoutDirection, menu) - IntOffset(room, room)
    }
}
