package moe.nikableh.censorka.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import moe.nikableh.censorka.domain.geometry.cropSideHandle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Android ignores excluded height past this much on each screen edge. A platform limit, so no theme token holds it. */
internal val MaxExcludedHeight = 200.dp

/**
 * Keeps system back away from [rects], in this layer's pixels, so a drag that starts there reaches the canvas. Each
 * one is laid out as an empty box, because the modifier reads its rectangle only after a layout. It takes no touches.
 */
@Composable
internal fun BackGestureExclusions(
    modifier: Modifier = Modifier,
    rects: (canvas: Size) -> List<Rect>,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val canvas = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val density = LocalDensity.current
        rects(canvas).map { it.intersect(Rect(Offset.Zero, canvas)) }.filterNot { it.isEmpty }.forEach { rect ->
            Box(
                Modifier
                    .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                    .size(with(density) { rect.size.toDpSize() })
                    .systemGestureExclusion(),
            )
        }
    }
}

/**
 * The sides of a crop [frame] with [reach] round them, as far as they show on [canvas]. Where more than [maxHeight]
 * shows, only the handles count, at most three on each side.
 */
internal fun cropExclusions(
    frame: Rect,
    canvas: Rect,
    reach: Float,
    maxHeight: Float,
): List<Rect> {
    val sides = listOf(frame.left, frame.right)
    val top = max(frame.top, canvas.top)
    val bottom = min(frame.bottom, canvas.bottom)
    if (bottom - top + 2 * reach <= maxHeight) {
        return sides.map { x -> Rect(x - reach, top - reach, x + reach, bottom + reach) }
    }
    val handle = cropSideHandle(frame.top, frame.bottom, canvas.top, canvas.bottom, reach, length = 0f)?.start
    return sides.flatMap { x -> listOfNotNull(frame.top, handle, frame.bottom).map { y -> Rect(Offset(x, y), reach) } }
}

/**
 * The part of the image at [image] inside [area], with [reach] to either side, so a stroke may start at its edge. Both
 * are on screen. Past [maxHeight] it keeps the middle, which leaves back working above and below.
 */
internal fun imageExclusion(
    image: Rect,
    area: Rect,
    reach: Float,
    maxHeight: Float,
): Rect {
    val top = max(image.top, area.top)
    val bottom = min(image.bottom, area.bottom)
    val middle = (top + bottom) / 2
    val half = min(bottom - top, maxHeight) / 2
    return Rect(image.left - reach, middle - half, image.right + reach, middle + half)
}
