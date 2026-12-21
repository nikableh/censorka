package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.setFrom
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.render.StrokeGeometry
import moe.nikableh.censorka.render.geometry

/** How a stroke in progress looks. [width] is in source pixels. [ruler] is true for a bar the ruler locks. */
data class StrokeLook(
    val width: Float,
    val caps: EndCaps,
    val paint: StrokePaint,
    val ruler: Boolean = false,
) {
    fun shape(points: List<Point>): LayerShape.Stroke = LayerShape.Stroke.single(points, width, caps, ruler)
}

/** What fills a stroke in progress. Solid is exact. The others stand in for the renderer until the finger lifts. */
sealed interface StrokePaint {
    data class Solid(
        val color: Color,
    ) : StrokePaint

    /**
     * Blur or pixelate of the preview, which is [frame] pixels over the output frame, shown only inside the stroke.
     * [image] is stretched over [area] of it, which is the whole preview or a patch round the brush size preview or a
     * dragged layer.
     */
    class Effect(
        val image: ImageBitmap,
        val pixelated: Boolean,
        val frame: IntSize = IntSize(image.width, image.height),
        val area: IntRect = IntRect(IntOffset.Zero, frame),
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

/** Clips [draw] to the image's edge on screen, since the renderer draws nothing past it. */
fun DrawScope.clipToImage(
    outputSize: ImageSize,
    outputToScreen: Matrix,
    draw: DrawScope.() -> Unit,
) {
    val edge = Path().apply { addRect(Rect(0f, 0f, outputSize.width.toFloat(), outputSize.height.toFloat())) }
    edge.transform(outputToScreen)
    clipPath(edge) { draw() }
}

/** Draws one path, such as the stroke under the finger, as [drawStrokeShape] does. */
fun DrawScope.drawStroke(
    points: List<Point>,
    look: StrokeLook,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
    alpha: Float = 1f,
) {
    if (points.isNotEmpty()) {
        drawStrokeShape(look.shape(points), look.paint, sourceToScreen, outputSize, outputToScreen, alpha)
    }
}

/** Draws [stroke] as the mask rasterizer will, through the same [geometry], with [paint] at [alpha]. */
fun DrawScope.drawStrokeShape(
    stroke: LayerShape.Stroke,
    paint: StrokePaint,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
    alpha: Float = 1f,
) {
    for (geometry in stroke.geometry()) {
        val style =
            when (geometry) {
                is StrokeGeometry.Fill -> {
                    Fill
                }

                is StrokeGeometry.Line -> {
                    Stroke(
                        width = geometry.width,
                        cap = if (geometry.cap == android.graphics.Paint.Cap.ROUND) StrokeCap.Round else StrokeCap.Butt,
                        join = StrokeJoin.Round,
                    )
                }
            }
        drawPainted(geometry.path.asComposePath(), style, paint, sourceToScreen, outputSize, outputToScreen, alpha)
    }
}

/**
 * Draws [path], in source pixels, in [style] with [paint] at [alpha], which scales the paint's own alpha. An effect
 * shows its image only inside the path. The live stroke, the live area and a layer being dragged all draw through here.
 */
fun DrawScope.drawPainted(
    path: Path,
    style: DrawStyle,
    paint: StrokePaint,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
    alpha: Float = 1f,
) {
    when (paint) {
        is StrokePaint.Solid -> {
            withTransform({ transform(sourceToScreen) }) { drawPath(path, paint.color, alpha = alpha, style = style) }
        }

        is StrokePaint.Pending -> {
            withTransform({ transform(sourceToScreen) }) { drawPath(path, paint.color, alpha = alpha, style = style) }
        }

        is StrokePaint.Effect -> {
            val image =
                Paint().apply {
                    shader = paint.shader(outputSize, outputToScreen)
                    blendMode = BlendMode.SrcIn
                    filterQuality = if (paint.pixelated) FilterQuality.None else FilterQuality.Low
                }
            drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), Paint().apply { this.alpha = alpha }) }
            withTransform({ transform(sourceToScreen) }) { drawPath(path, Color.Black, style = style) }
            drawIntoCanvas {
                it.drawRect(Rect(Offset.Zero, size), image)
                it.restore()
            }
        }
    }
}

/**
 * The effect image placed on screen. Past the image's edges it mirrors, so the brush size preview of a mark larger than
 * the image, the one path drawn past them, shows the effect of the image there and never the black it is
 * masked with.
 */
private fun StrokePaint.Effect.shader(
    outputSize: ImageSize,
    outputToScreen: Matrix,
): Shader {
    val imageToScreen =
        Matrix(outputToScreen.values.copyOf()).apply {
            scale(outputSize.width / frame.width.toFloat(), outputSize.height / frame.height.toFloat())
            translate(area.left.toFloat(), area.top.toFloat())
            scale(area.width / image.width.toFloat(), area.height / image.height.toFloat())
        }
    return ImageShader(image, TileMode.Mirror, TileMode.Mirror).apply {
        setLocalMatrix(android.graphics.Matrix().apply { setFrom(imageToScreen) })
    }
}

/** A patch of an effect, [image] stretched over [area] of the preview, in its pixels. */
class EffectPatch(
    val image: ImageBitmap,
    val area: PixelRect,
)
