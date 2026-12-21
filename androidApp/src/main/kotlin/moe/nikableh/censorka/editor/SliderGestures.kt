package moe.nikableh.censorka.editor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import moe.nikableh.censorka.theme.ComponentSizes
import kotlin.math.abs

/**
 * Takes every touch on a Material slider and reports where its handle goes, from 0 to 1. Material's own drag gives way
 * to a scroll or a sheet around it when the finger moves more down than sideways, and the slider then stays put.
 *
 * The handle follows the finger once it has moved sideways by the touch slop, and a tap brings it there. A drag straight
 * up or down does nothing.
 */
suspend fun PointerInputScope.sliderGestures(
    interactions: MutableInteractionSource,
    rtl: Boolean,
    onMove: (Float) -> Unit,
    onRelease: () -> Unit,
) {
    val handle = ComponentSizes.sliderHandleWidth.toPx()

    fun moveTo(x: Float) {
        val fraction = ((x - handle / 2) / (size.width - handle)).coerceIn(0f, 1f)
        onMove(if (rtl) 1f - fraction else fraction)
    }

    awaitEachGesture {
        // The initial pass runs before Material's slider inside and before the scroll and the sheet outside take a drag
        val down = awaitFirstDown(pass = PointerEventPass.Initial)
        down.consume()
        val press = PressInteraction.Press(down.position)
        interactions.tryEmit(press)
        var dragging = false
        var tapping = true
        try {
            do {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                // A cancelled gesture ends with an up that is already consumed
                val cancelled = change.isConsumed
                change.consume()
                val moved = change.position - down.position
                if (abs(moved.x) > viewConfiguration.touchSlop) dragging = true
                if (cancelled || moved.getDistance() > viewConfiguration.touchSlop) tapping = false
                val tapped = tapping && !change.pressed
                if (tapped || (dragging && !cancelled)) moveTo(change.position.x)
                if (tapped || (dragging && !change.pressed)) onRelease()
            } while (change.pressed)
        } finally {
            interactions.tryEmit(PressInteraction.Release(press))
        }
    }
}
