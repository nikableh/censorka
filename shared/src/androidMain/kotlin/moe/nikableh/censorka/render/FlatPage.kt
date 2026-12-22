package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The page that [corners] mark in this bitmap, which holds the photo of [photoSize] at some scale, flat and at the same
 * scale. The preview, the thumbnails and the export all flatten here, before any redaction is drawn.
 */
fun Bitmap.flattened(
    photoSize: ImageSize,
    corners: PageCorners,
): Bitmap {
    val scaleX = width / photoSize.width.toFloat()
    val scaleY = height / photoSize.height.toFloat()
    val flat = corners.flatSize(photoSize)
    val page =
        createBitmap(
            max(1, (flat.width * scaleX).roundToInt()),
            max(1, (flat.height * scaleY).roundToInt()),
            Bitmap.Config.ARGB_8888,
            hasAlpha(),
            ColorSpace.get(ColorSpace.Named.SRGB),
        )
    val from = corners.points.flatMap { listOf(it.x * scaleX, it.y * scaleY) }.toFloatArray()
    val to =
        PageCorners
            .whole(ImageSize(page.width, page.height))
            .points
            .flatMap { (x, y) -> listOf(x, y) }
            .toFloatArray()
    // A shader repeats the photo's last pixels past its edge, where drawing the bitmap would fade them out
    val shader = BitmapShader(this, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(Matrix().apply { setPolyToPoly(from, 0, to, 0, corners.points.size) })
    Canvas(page).drawPaint(Paint(Paint.FILTER_BITMAP_FLAG).also { it.shader = shader })
    return page
}
