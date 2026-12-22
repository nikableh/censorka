package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import kotlin.math.floor
import kotlin.math.roundToInt

/** Full resolution reads of the page that [corners] mark in [photo], flat as the preview and the export show it. */
class FlattenedRegionReader(
    private val photo: SourceRegionReader,
    corners: PageCorners,
) : SourceRegionReader {
    override val imageSize: ImageSize = corners.flatSize(photo.imageSize)
    private val toPhoto = corners.toPhoto(photo.imageSize)

    override suspend fun read(
        rect: PixelRect,
        sampleSize: Int,
    ): Pixels {
        val step = sampleSize.coerceAtLeast(1)
        val width = (rect.width + step - 1) / step
        val height = (rect.height + step - 1) / step
        // Straight lines stay straight, so the corners reach as far as anything between them
        val reached =
            listOf(rect.left to rect.top, rect.right to rect.top, rect.right to rect.bottom, rect.left to rect.bottom)
                .map { (x, y) -> toPhoto.map(Point(x.toFloat(), y.toFloat())) }
        val area =
            Rect
                .of(reached)
                .inflate(step + 1f)
                .covering()
                .intersect(PixelRect.of(photo.imageSize))
        val pixels = photo.read(area, step)
        val scaleX = pixels.width / area.width.toDouble()
        val scaleY = pixels.height / area.height.toDouble()
        val out = IntArray(width * height)
        for (row in 0 until height) {
            val y = rect.top + (row + 0.5) * step
            for (column in 0 until width) {
                val x = rect.left + (column + 0.5) * step
                val depth = toPhoto.depth(x, y)
                out[row * width + column] =
                    pixels.between(
                        (toPhoto.mapX(x, y, depth) - area.left) * scaleX - 0.5,
                        (toPhoto.mapY(x, y, depth) - area.top) * scaleY - 0.5,
                    )
            }
        }
        return Pixels(width, height, out)
    }

    override fun close() = photo.close()
}

/** The colour at a point between pixel centres, from the four round it. A pixel counts by its alpha, as it is drawn. */
private fun Pixels.between(
    x: Double,
    y: Double,
): Int {
    val left = floor(x).toInt()
    val top = floor(y).toInt()
    val x0 = left.coerceIn(0, width - 1)
    val x1 = (left + 1).coerceIn(0, width - 1)
    val y0 = top.coerceIn(0, height - 1)
    val y1 = (top + 1).coerceIn(0, height - 1)
    val u = x - left
    val v = y - top
    val a = this[x0, y0]
    val b = this[x1, y0]
    val c = this[x0, y1]
    val d = this[x1, y1]
    if (a == b && a == c && a == d) return a
    val wa = (1 - u) * (1 - v) * (a ushr 24)
    val wb = u * (1 - v) * (b ushr 24)
    val wc = (1 - u) * v * (c ushr 24)
    val wd = u * v * (d ushr 24)
    val alpha = wa + wb + wc + wd
    if (alpha <= 0.0) return 0

    fun channel(shift: Int): Int {
        val sum = wa * (a shr shift and 0xFF) + wb * (b shr shift and 0xFF) + wc * (c shr shift and 0xFF) + wd * (d shr shift and 0xFF)
        return (sum / alpha).roundToInt().coerceIn(0, 255) shl shift
    }
    return (alpha.roundToInt().coerceIn(0, 255) shl 24) or channel(16) or channel(8) or channel(0)
}
