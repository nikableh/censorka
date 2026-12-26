package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withRotation
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.render.Mask
import moe.nikableh.censorka.domain.render.MaskRasterizer
import moe.nikableh.censorka.domain.render.PixelRect
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Draws layer geometry with android.graphics into an ALPHA_8 bitmap the size of the layer's bounds. Nothing is
 * antialiased, so a pixel is covered whole when its centre lies inside the shape and not at all when it does not. A
 * stroke too thin to be sure of a centre covers the pixels it runs through, see [geometry].
 */
class AndroidMaskRasterizer : MaskRasterizer {
    override fun rasterize(
        shape: LayerShape,
        scale: Float,
        width: Int,
        height: Int,
    ): Mask? {
        val (bitmap, left, top) = maskBitmap(shape, scale, PixelRect(0, 0, width, height)) ?: return null
        try {
            val buffer = ByteBuffer.allocate(bitmap.rowBytes * bitmap.height)
            bitmap.copyPixelsToBuffer(buffer)
            val rows = buffer.array()
            // A mask of a large photo is tens of megabytes, so rows with no padding are not copied
            if (bitmap.rowBytes == bitmap.width) return Mask(left, top, bitmap.width, bitmap.height, rows)
            val coverage = ByteArray(bitmap.width * bitmap.height)
            for (y in 0 until bitmap.height) System.arraycopy(rows, y * bitmap.rowBytes, coverage, y * bitmap.width, bitmap.width)
            return Mask(left, top, bitmap.width, bitmap.height, coverage)
        } finally {
            bitmap.recycle()
        }
    }
}

/** An ALPHA_8 [bitmap] of what a layer covers, with its corner at ([left], [top]). */
data class MaskBitmap(
    val bitmap: Bitmap,
    val left: Int,
    val top: Int,
)

/** What [shape] covers of [within], where one image pixel spans [scale] pixels. Null when its bounds lie outside. */
fun maskBitmap(
    shape: LayerShape,
    scale: Float,
    within: PixelRect,
): MaskBitmap? {
    val bounds = shape.bounds() ?: return null
    // One pixel of slack, since Skia rounds an edge to a fraction of a pixel
    val left = (floor(bounds.left * scale).toInt() - 1).coerceIn(within.left, within.right)
    val top = (floor(bounds.top * scale).toInt() - 1).coerceIn(within.top, within.bottom)
    val right = (ceil(bounds.right * scale).toInt() + 1).coerceIn(within.left, within.right)
    val bottom = (ceil(bounds.bottom * scale).toInt() + 1).coerceIn(within.top, within.bottom)
    if (right <= left || bottom <= top) return null
    val bitmap = createBitmap(right - left, bottom - top, Bitmap.Config.ALPHA_8)
    val canvas = Canvas(bitmap)
    canvas.translate(-left.toFloat(), -top.toFloat())
    canvas.scale(scale, scale)
    drawCoverage(canvas, shape, scale)
    return MaskBitmap(bitmap, left, top)
}

/**
 * Draws what [shape] covers as opaque pixels onto [canvas], which is in source pixels and must hold nothing else yet,
 * such as a new layer. One source pixel spans [scale] of the canvas's own.
 */
fun drawCoverage(
    canvas: Canvas,
    shape: LayerShape,
    scale: Float,
) {
    val sections = shape.sections
    for (part in sections) {
        // An erase takes away all it finds on its canvas, so each of several parts has one of its own
        val saved = if (sections.size > 1) canvas.saveLayer(null, null) else canvas.save()
        when (val plain = part.shape) {
            is LayerShape.Stroke -> drawPaths(canvas, plain.paths, scale)
            is LayerShape.Region -> drawRegion(canvas, plain.parts)
            is LayerShape.Framed -> drawRegion(canvas, listOf(RegionPart(CombineOp.Add, plain.reach)))
        }
        if (part.erases.isNotEmpty()) drawPaths(canvas, part.erases, scale)
        canvas.restoreToCount(saved)
    }
}

private fun drawPaths(
    canvas: Canvas,
    paths: List<StrokePath>,
    scale: Float,
) {
    for (geometry in paths.geometry(scale)) draw(canvas, geometry, hardPaint(erases = geometry.erases))
}

// Paint() antialiases by default from Android 10 on
private fun hardPaint(erases: Boolean) =
    Paint().apply {
        isAntiAlias = false
        if (erases) xfermode = eraseMode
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
        paint.strokeCap = Paint.Cap.ROUND
    }
    canvas.drawPath(geometry.path, paint)
}

private fun drawRegion(
    canvas: Canvas,
    parts: List<RegionPart>,
) {
    val add = hardPaint(erases = false)
    val subtract = hardPaint(erases = true)
    for (part in parts) {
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
