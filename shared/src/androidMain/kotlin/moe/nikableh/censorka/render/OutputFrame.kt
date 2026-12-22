package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.outputToSource
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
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
 *
 * Only a straightened image is resampled at full size. Without straighten each output pixel is one source pixel, so nothing of a
 * pixel the crop leaves out gets into the file.
 */
fun Bitmap.toOutputFrame(
    imageSize: ImageSize,
    transform: ImageTransform,
): Bitmap {
    if (transform.isIdentity) return this
    val fullSize = width == imageSize.width && height == imageSize.height
    return when {
        transform.straightenDegrees != 0f -> resampled(imageSize, transform)
        transform.crop == null || fullSize -> cutOut(transform.shownPixels(imageSize), transform)
        else -> cropOfShrunk(imageSize, transform)
    }
}

private fun Bitmap.resampled(
    imageSize: ImageSize,
    transform: ImageTransform,
): Bitmap {
    val target = targetFor(imageSize, transform)
    Canvas(target).drawBitmap(
        this,
        outputMatrix(imageSize, transform, width, height),
        Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
    )
    return target
}

private fun Bitmap.targetFor(
    imageSize: ImageSize,
    transform: ImageTransform,
): Bitmap {
    val scale = width / imageSize.width.toFloat()
    val output = outputSize(imageSize, transform)
    return createBitmap(
        max(1, (output.width * scale).roundToInt()),
        max(1, (output.height * scale).roundToInt()),
        Bitmap.Config.ARGB_8888,
    )
}

/** The source pixels the crop keeps, or null for all of them. */
private fun ImageTransform.shownPixels(imageSize: ImageSize): Rect? {
    if (crop == null) return null
    val output = outputSize(imageSize, this)
    val a = outputToSource(Point(0f, 0f), imageSize, this)
    val b = outputToSource(Point(output.width.toFloat(), output.height.toFloat()), imageSize, this)
    return Rect(
        min(a.x, b.x).roundToInt(),
        min(a.y, b.y).roundToInt(),
        max(a.x, b.x).roundToInt(),
        max(a.y, b.y).roundToInt(),
    )
}

/** [part] of this bitmap, or all of it, turned and flipped as [transform] says, pixel for pixel. */
private fun Bitmap.cutOut(
    part: Rect?,
    transform: ImageTransform,
): Bitmap {
    val size = if (part == null) ImageSize(width, height) else ImageSize(part.width(), part.height())
    val turned = transform.copy(crop = null)
    val output = outputSize(size, turned)
    val target = createBitmap(output.width, output.height, Bitmap.Config.ARGB_8888)
    // Each bitmap pixel is a source pixel of an image as large as the part, which then turns about its own centre
    val matrix = outputMatrix(size, turned, size.width, size.height)
    if (part != null) matrix.preTranslate(-part.left.toFloat(), -part.top.toFloat())
    Canvas(target).drawBitmap(this, matrix, Paint().apply { isFilterBitmap = false })
    return target
}

/**
 * The crop of a preview smaller than the source, whose pixels do not line up with the crop. It draws only the preview
 * pixels made from the pixels the crop keeps, and repeats the outermost ones up to the crop's edge.
 */
private fun Bitmap.cropOfShrunk(
    imageSize: ImageSize,
    transform: ImageTransform,
): Bitmap {
    val shown = transform.shownPixels(imageSize)!!
    val (left, right) = pixelsWithin(shown.left, shown.right, imageSize.width, width)
    val (top, bottom) = pixelsWithin(shown.top, shown.bottom, imageSize.height, height)
    val inner = Bitmap.createBitmap(this, left, top, right - left, bottom - top)
    val shader = BitmapShader(inner, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(
        outputMatrix(imageSize, transform, width, height).apply { preTranslate(left.toFloat(), top.toFloat()) },
    )
    val target = targetFor(imageSize, transform)
    Canvas(target).drawPaint(Paint(Paint.FILTER_BITMAP_FLAG).also { it.shader = shader })
    return target
}

/**
 * The preview pixels, out of [shrunk], that a decoder made from source pixels [from] until [to] of [size] alone. It
 * reads one preview pixel either way of a pixel's middle at most. A crop too thin to hold one gets the pixel in its middle.
 */
private fun pixelsWithin(
    from: Int,
    to: Int,
    size: Int,
    shrunk: Int,
): Pair<Int, Int> {
    val scale = shrunk / size.toFloat()
    val first = if (from <= 0) 0 else ceil(from * scale + DECODE_REACH).toInt()
    val last = if (to >= size) shrunk else floor(to * scale - DECODE_REACH).toInt()
    if (last > first) return first to last
    val middle = ((from + to) / 2f * scale).toInt().coerceIn(0, shrunk - 1)
    return middle to middle + 1
}

/** How far past a preview pixel's own edge the decoder reads, in preview pixels. */
private const val DECODE_REACH = 0.5f
