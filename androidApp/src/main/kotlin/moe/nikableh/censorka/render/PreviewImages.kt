package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RenderMode
import moe.nikableh.censorka.domain.render.SmartFillColours
import kotlin.math.max
import kotlin.math.roundToInt

/** The image as the user sees it with every layer hidden, and with the visible layers drawn, both in the output frame. */
class PreviewImages(
    val original: Bitmap,
    val redacted: Bitmap,
)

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

/** Draws [source] through the image transform into a new bitmap of the output size at the same scale. */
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
        )
    Canvas(target).drawBitmap(
        this,
        outputMatrix(imageSize, transform, width, height),
        Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
    )
    return target
}

/**
 * Renders [document]'s visible layers over a copy of [base], the decoded source, and puts both through the image
 * transform. [base] is never written, so hold to compare can draw it as it came from the decoder.
 */
suspend fun RedactionRenderer.renderPreview(
    document: Document,
    base: Bitmap,
    smartFill: SmartFillColours,
    compute: CoroutineDispatcher,
): PreviewImages {
    val copy = withContext(compute) { base.copy(Bitmap.Config.ARGB_8888, true) }
    render(document, copy, RenderMode.Preview, smartFill)
    return withContext(compute) {
        PreviewImages(
            original = base.toOutputFrame(document.imageSize, document.transform),
            redacted = copy.toOutputFrame(document.imageSize, document.transform),
        )
    }
}

/** The preview decode size: the window's longer side times 1.5, so a zoom of 1.5 still meets screen pixels. */
fun previewMaxSide(
    windowWidthPx: Int,
    windowHeightPx: Int,
): Int = (max(windowWidthPx, windowHeightPx) * PREVIEW_SCALE).roundToInt().coerceIn(1, PREVIEW_MAX_SIDE)

private const val PREVIEW_SCALE = 1.5f

// Two ARGB copies of a 4096 by 3072 preview take 100 MB, about what a phone app may hold
private const val PREVIEW_MAX_SIDE = 4096
