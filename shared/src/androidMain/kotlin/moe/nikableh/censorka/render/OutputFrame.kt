package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Maps the pixels of [bitmap], which holds the source at some scale, to output pixels of [transform] at the same
 * scale. Built from three mapped corners, so it follows `sourceToOutput` and never re-derives its order of steps.
 */
fun outputMatrix(
    imageSize: ImageSize,
    transform: ImageTransform,
    bitmapWidth: Int,
    bitmapHeight: Int,
): Matrix {
    val scale = bitmapWidth / imageSize.width.toFloat()
    val corners = listOf(Point(0f, 0f), Point(imageSize.width.toFloat(), 0f), Point(0f, imageSize.height.toFloat()))
    val dst = FloatArray(6)
    corners.forEachIndexed { i, corner ->
        val mapped = sourceToOutput(corner, imageSize, transform)
        dst[i * 2] = mapped.x * scale
        dst[i * 2 + 1] = mapped.y * scale
    }
    val src = floatArrayOf(0f, 0f, bitmapWidth.toFloat(), 0f, 0f, bitmapHeight.toFloat())
    return Matrix().apply { setPolyToPoly(src, 0, dst, 0, 3) }
}

/**
 * Draws [this] through the image transform into a new bitmap of the output size at the same scale. The preview and
 * export both call this, so the file is cropped and turned exactly as the editor shows it.
 */
fun Bitmap.toOutputFrame(
    imageSize: ImageSize,
    transform: ImageTransform,
): Bitmap {
    if (transform.isIdentity) return this
    val scale = width / imageSize.width.toFloat()
    val output = outputSize(imageSize, transform)
    val target =
        createBitmap(
            max(1, (output.width * scale).roundToInt()),
            max(1, (output.height * scale).roundToInt()),
            Bitmap.Config.ARGB_8888,
        )
    Canvas(target).drawBitmap(
        this,
        outputMatrix(imageSize, transform, width, height),
        Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
    )
    return target
}
