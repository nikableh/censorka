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
import kotlin.math.hypot
import kotlin.math.max

/** How the brush size preview's mark looks. [width] is in source pixels. */
data class StrokeLook(
    val width: Float,
    val caps: EndCaps,
    val paint: StrokePaint,
)

/** What fills the brush size preview's mark. */
sealed interface StrokePaint {
    /** A plain colour, which also stands in for an effect still being made. */
    data class Solid(
        val color: Color,
    ) : StrokePaint

    /**
     * Blur or pixelate of the preview, which is [frame] pixels over the output frame, shown only inside the mark.
     * [image] is a patch stretched over [area] of it.
     */
    class Effect(
        val image: ImageBitmap,
        val pixelated: Boolean,
        val frame: IntSize,
        val area: IntRect,
    ) : StrokePaint
}

/**
 * Draws the image in the output frame, scaled to [outputSize] and placed by [outputToScreen]. Zoomed in, it shows its
 * pixels as [zoomFilter] says.
 */
fun DrawScope.drawOutputImage(
    image: ImageBitmap,
    outputSize: ImageSize,
    outputToScreen: Matrix,
    filterQuality: FilterQuality = zoomFilter(outputToScreen, outputSize.width / image.width.toFloat()),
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

/**
 * How to draw an image whose pixels are [pixelSize] wide before [toScreen]: as sharp squares once each is [SHARP_FROM]
 * screen pixels wide, and smooth below that, where squares would come out one or two screen pixels wide by turns.
 */
fun zoomFilter(
    toScreen: Matrix,
    pixelSize: Float,
): FilterQuality {
    val across = hypot(toScreen.values[Matrix.ScaleX], toScreen.values[Matrix.SkewY])
    val down = hypot(toScreen.values[Matrix.SkewX], toScreen.values[Matrix.ScaleY])
    // A flip in crop squeezes one side through zero, which is no zoom
    return if (max(across, down) * pixelSize >= SHARP_FROM) FilterQuality.None else FilterQuality.Low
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

/**
 * Draws the brush's mark at [at], in source pixels, through the [geometry] the mask rasterizer uses. An effect shows its
 * image only inside the mark.
 */
fun DrawScope.drawMark(
    at: Point,
    look: StrokeLook,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
) {
    val paint = look.paint
    for (geometry in LayerShape.Stroke.single(listOf(at), look.width, look.caps).geometry()) {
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
        val path = geometry.path.asComposePath()
        when (paint) {
            is StrokePaint.Solid -> {
                withTransform({ transform(sourceToScreen) }) { drawPath(path, paint.color, style = style) }
            }

            is StrokePaint.Effect -> {
                val image =
                    Paint().apply {
                        shader = paint.shader(outputSize, outputToScreen)
                        blendMode = BlendMode.SrcIn
                        filterQuality = if (paint.pixelated) FilterQuality.None else FilterQuality.Low
                    }
                drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), Paint()) }
                withTransform({ transform(sourceToScreen) }) { drawPath(path, Color.Black, style = style) }
                drawIntoCanvas {
                    it.drawRect(Rect(Offset.Zero, size), image)
                    it.restore()
                }
            }
        }
    }
}

/**
 * The effect image placed on screen. Past the image's edges it mirrors, so a mark larger than the image shows the effect of the image there and never the black it is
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

private const val SHARP_FROM = 2f
