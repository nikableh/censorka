package moe.nikableh.censorka.ui

import android.graphics.BlurMaskFilter
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativePaint

/**
 * The shadow of a sheet or panel that stands on the bottom edge of the screen, in pixels. Compose's drop shadow ends its
 * picture [blur] from the shape, but at that distance the blur still has about 4 percent of its strength, so an edge
 * shows there. A mask filter draws the blur to its end.
 */
class BottomEdgeShadow(
    private val offsetY: Float,
    private val blur: Float,
    private val corner: Float,
    color: Color,
) {
    private val opacity = color.alpha
    private val paint =
        Paint().apply {
            this.color = color
            nativePaint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        }

    /** Draws it for a shape whose top edge is at [top], as wide as [size] times [scaleX] about its middle. */
    fun DrawScope.draw(
        size: Size,
        top: Float = 0f,
        scaleX: Float = 1f,
        alpha: Float = 1f,
    ) {
        paint.alpha = opacity * alpha
        val inset = size.width * (1 - scaleX) / 2
        // The far end goes well past the screen, so its round corners and its blur never show
        val bottom = top + size.height + corner + blur * 2
        drawIntoCanvas { it.drawRoundRect(inset, top + offsetY, size.width - inset, bottom, corner, corner, paint) }
    }
}
