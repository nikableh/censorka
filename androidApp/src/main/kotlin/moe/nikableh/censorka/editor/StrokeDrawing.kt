package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.render.StrokeGeometry
import moe.nikableh.censorka.render.geometry

/** How a stroke in progress looks. [width] is in source pixels. [ruler] is true for a bar the ruler locks. */
data class StrokeLook(
    val width: Float,
    val caps: EndCaps,
    val paint: StrokePaint,
    val ruler: Boolean = false,
)

/** What fills a stroke in progress. Solid is exact. The others stand in for the renderer until the finger lifts. */
sealed interface StrokePaint {
    data class Solid(
        val color: Color,
    ) : StrokePaint

    /** Blur or pixelate of the whole preview, in the output frame, shown only inside the stroke. */
    class Effect(
        val image: ImageBitmap,
        val pixelated: Boolean,
    ) : StrokePaint

    /** Blur or pixelate whose effect image is still being made. */
    data class Pending(
        val color: Color,
    ) : StrokePaint
}

/** Draws the image in the output frame, scaled to [outputSize] and placed by [outputToScreen]. */
fun DrawScope.drawOutputImage(
    image: ImageBitmap,
    outputSize: ImageSize,
    outputToScreen: Matrix,
    filterQuality: FilterQuality,
    blendMode: BlendMode = BlendMode.SrcOver,
    alpha: Float = 1f,
) = withTransform({ transform(outputToScreen) }) {
    drawImage(
        image = image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(outputSize.width, outputSize.height),
        filterQuality = filterQuality,
        blendMode = blendMode,
        alpha = alpha,
    )
}

/** Draws [points] as the mask rasterizer will, through the same [geometry]. */
fun DrawScope.drawStroke(
    points: List<Point>,
    look: StrokeLook,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
) {
    if (points.isEmpty()) return
    val geometry = LayerShape.Stroke(points, look.width, look.caps, look.ruler).geometry()
    val path = geometry.path.asComposePath()
    val style =
        when (geometry) {
            is StrokeGeometry.Fill -> {
                Fill
            }

            is StrokeGeometry.Line -> {
                Stroke(
                    width = look.width,
                    cap = if (geometry.cap == android.graphics.Paint.Cap.ROUND) StrokeCap.Round else StrokeCap.Butt,
                    join = StrokeJoin.Round,
                )
            }
        }
    when (val paint = look.paint) {
        is StrokePaint.Solid -> {
            withTransform({ transform(sourceToScreen) }) { drawPath(path, paint.color, style = style) }
        }

        is StrokePaint.Pending -> {
            withTransform({ transform(sourceToScreen) }) { drawPath(path, paint.color, style = style) }
        }

        is StrokePaint.Effect -> {
            drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), Paint()) }
            withTransform({ transform(sourceToScreen) }) { drawPath(path, Color.Black, style = style) }
            drawOutputImage(
                image = paint.image,
                outputSize = outputSize,
                outputToScreen = outputToScreen,
                filterQuality = if (paint.pixelated) FilterQuality.None else FilterQuality.Low,
                blendMode = BlendMode.SrcIn,
            )
            drawIntoCanvas { it.restore() }
        }
    }
}
