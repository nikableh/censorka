package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.TipShape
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
    ): Mask? {
        val bounds = shape.bounds() ?: return null
        // One pixel of slack for antialiased edges
        val left = (floor(bounds.left * scale).toInt() - 1).coerceIn(0, width)
        val top = (floor(bounds.top * scale).toInt() - 1).coerceIn(0, height)
        val right = (ceil(bounds.right * scale).toInt() + 1).coerceIn(0, width)
        val bottom = (ceil(bounds.bottom * scale).toInt() + 1).coerceIn(0, height)
        val maskWidth = right - left
        val maskHeight = bottom - top
        if (maskWidth <= 0 || maskHeight <= 0) return null
        val bitmap = Bitmap.createBitmap(maskWidth, maskHeight, Bitmap.Config.ALPHA_8)
        try {
            val canvas = Canvas(bitmap)
            canvas.translate(-left.toFloat(), -top.toFloat())
            canvas.scale(scale, scale)
            when (shape) {
                is LayerShape.Stroke -> drawStroke(canvas, shape)
                is LayerShape.Region -> drawRegion(canvas, shape)
            }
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

    private fun drawStroke(
        canvas: Canvas,
        stroke: LayerShape.Stroke,
    ) {
        val single = stroke.points.size == 1
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke.width
                // A miter would reach past half the width, outside the bounds that hit testing and the mask box use
                strokeJoin = if (stroke.tip == TipShape.Round) Paint.Join.ROUND else Paint.Join.BEVEL
                strokeCap =
                    when {
                        stroke.caps == EndCaps.Round -> Paint.Cap.ROUND

                        // A flat cap on a single point would draw nothing at all
                        single -> Paint.Cap.SQUARE

                        else -> Paint.Cap.BUTT
                    }
            }
        val path = Path()
        val first = stroke.points.first()
        path.moveTo(first.x, first.y)
        if (single) path.lineTo(first.x, first.y)
        for (point in stroke.points.drop(1)) path.lineTo(point.x, point.y)
        canvas.drawPath(path, paint)
    }

    private fun drawRegion(
        canvas: Canvas,
        region: LayerShape.Region,
    ) {
        val add = Paint(Paint.ANTI_ALIAS_FLAG)
        val subtract = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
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
        val saved = canvas.save()
        canvas.rotate(degrees, center.x, center.y)
        canvas.draw()
        canvas.restoreToCount(saved)
    }

    private fun outline(points: List<Point>): Path =
        Path().apply {
            fillType = Path.FillType.WINDING
            points.firstOrNull()?.let { moveTo(it.x, it.y) }
            for (point in points.drop(1)) lineTo(point.x, point.y)
            close()
        }
}
