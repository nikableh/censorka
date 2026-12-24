package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect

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
