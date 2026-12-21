package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.render.Mask
import moe.nikableh.censorka.domain.render.MaskRasterizer
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.floor

/** Draws layer geometry with android.graphics into an ALPHA_8 bitmap the size of the layer's bounds. */
class AndroidMaskRasterizer : MaskRasterizer {
    override fun rasterize(
        shape: LayerShape,
        scale: Float,
        width: Int,
        height: Int,
    ): Mask? = rasterize(shape, Matrix().apply { setScale(scale, scale) }, width, height)

    /** Rasterises [shape] onto [width] by [height] pixels, with [sourceToPixels] taking image pixels there. */
    fun rasterize(
        shape: LayerShape,
        sourceToPixels: Matrix,
        width: Int,
        height: Int,
    ): Mask? {
        val bounds = shape.bounds() ?: return null
        val box = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom).also(sourceToPixels::mapRect)
        // One pixel of slack for antialiased edges
        val left = (floor(box.left).toInt() - 1).coerceIn(0, width)
        val top = (floor(box.top).toInt() - 1).coerceIn(0, height)
        val right = (ceil(box.right).toInt() + 1).coerceIn(0, width)
        val bottom = (ceil(box.bottom).toInt() + 1).coerceIn(0, height)
        val maskWidth = right - left
        val maskHeight = bottom - top
        if (maskWidth <= 0 || maskHeight <= 0) return null
        val bitmap = createBitmap(maskWidth, maskHeight, Bitmap.Config.ALPHA_8)
        try {
            val canvas = Canvas(bitmap)
            canvas.translate(-left.toFloat(), -top.toFloat())
            canvas.concat(sourceToPixels)
            drawCoverage(canvas, shape, 1f / sourceToPixels.mapRadius(1f))
            val buffer = ByteBuffer.allocate(bitmap.rowBytes * maskHeight)
            bitmap.copyPixelsToBuffer(buffer)
            val rows = buffer.array()
            val coverage = ByteArray(maskWidth * maskHeight)
            for (y in 0 until maskHeight) System.arraycopy(rows, y * bitmap.rowBytes, coverage, y * maskWidth, maskWidth)
            return Mask(left, top, maskWidth, maskHeight, coverage)
        } finally {
            bitmap.recycle()
        }
    }
}

/**
 * Draws [shape]'s coverage as alpha onto [canvas], which is in source pixels and must hold nothing else yet, such as a
 * new layer. [pixel] is the size of one of its pixels in source pixels.
 */
fun drawCoverage(
    canvas: Canvas,
    shape: LayerShape,
    pixel: Float,
) {
    val sections = shape.sections
    for (part in sections) {
        // An erase takes away all it finds on its canvas, so each of several parts has one of its own
        val saved = if (sections.size > 1) canvas.saveLayer(null, addUp) else canvas.save()
        when (val plain = part.shape) {
            is LayerShape.Stroke -> drawPaths(canvas, plain.paths, plain.ruler, pixel)
            is LayerShape.Region -> drawRegion(canvas, plain)
        }
        if (part.erases.isNotEmpty()) drawPaths(canvas, part.erases, ruler = false, pixel)
        canvas.restoreToCount(saved)
    }
}

private fun drawPaths(
    canvas: Canvas,
    paths: List<StrokePath>,
    ruler: Boolean,
    pixel: Float,
) {
    for (geometry in paths.geometry(ruler)) {
        if (geometry.erases) subtract(canvas, geometry, pixel) else draw(canvas, geometry, Paint(Paint.ANTI_ALIAS_FLAG))
    }
}

/**
 * Takes the coverage of [geometry] off what is there. DST_OUT would multiply the two instead, and where an erase runs
 * along a stroke's own edge a quarter of the half covered pixels would stay, a faint outline. Canvas can add coverage
 * but not subtract it, so the erase is added between two inversions. [pixel] is the size of a mask pixel in source
 * pixels.
 */
private fun subtract(
    canvas: Canvas,
    geometry: StrokeGeometry,
    pixel: Float,
) {
    val reach = RectF().also { geometry.path.computeBounds(it, true) }
    // Clear of the antialiased edge, which reaches a pixel of the mask past the shape
    val slack = 2f * pixel + if (geometry is StrokeGeometry.Line) geometry.width / 2f else 0f
    reach.inset(-slack, -slack)
    canvas.withClip(reach) {
        drawPaint(invert)
        draw(this, geometry, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = addMode })
        drawPaint(invert)
    }
}

private fun draw(
    canvas: Canvas,
    geometry: StrokeGeometry,
    paint: Paint,
) {
    if (geometry is StrokeGeometry.Line) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = geometry.width
        // A miter would reach past half the width, outside the bounds that hit testing and the mask box use
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = geometry.cap
    }
    canvas.drawPath(geometry.path, paint)
}

private fun drawRegion(
    canvas: Canvas,
    region: LayerShape.Region,
) {
    val add = Paint(Paint.ANTI_ALIAS_FLAG)
    val subtract = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = eraseMode }
    for (part in region.parts) {
        val paint = if (part.op == CombineOp.Add) add else subtract
        when (val primitive = part.primitive) {
            is RegionPrimitive.Rectangle -> {
                rotated(canvas, primitive.center, primitive.rotationDegrees) {
                    drawRect(
                        primitive.center.x - primitive.width / 2f,
                        primitive.center.y - primitive.height / 2f,
                        primitive.center.x + primitive.width / 2f,
                        primitive.center.y + primitive.height / 2f,
                        paint,
                    )
                }
            }

            is RegionPrimitive.Ellipse -> {
                rotated(canvas, primitive.center, primitive.rotationDegrees) {
                    drawOval(
                        primitive.center.x - primitive.width / 2f,
                        primitive.center.y - primitive.height / 2f,
                        primitive.center.x + primitive.width / 2f,
                        primitive.center.y + primitive.height / 2f,
                        paint,
                    )
                }
            }

            is RegionPrimitive.Lasso -> {
                canvas.drawPath(outline(primitive.points), paint)
            }

            is RegionPrimitive.Polygon -> {
                canvas.drawPath(outline(primitive.points), paint)
            }
        }
    }
}

private inline fun rotated(
    canvas: Canvas,
    center: Point,
    degrees: Float,
    draw: Canvas.() -> Unit,
) {
    canvas.withRotation(degrees, center.x, center.y, draw)
}

private fun outline(points: List<Point>): Path =
    Path().apply {
        fillType = Path.FillType.WINDING
        points.firstOrNull()?.let { moveTo(it.x, it.y) }
        for (point in points.drop(1)) lineTo(point.x, point.y)
        close()
    }

private val eraseMode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
private val addMode = PorterDuffXfermode(PorterDuff.Mode.ADD)

// The coverage of parts that meet adds up, as that of two layers does, so no line shows between them
private val addUp = Paint().apply { xfermode = addMode }
private val invert = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.XOR) }
