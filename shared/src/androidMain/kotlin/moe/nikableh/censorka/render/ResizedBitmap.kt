package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import moe.nikableh.censorka.domain.geometry.ImageSize

/**
 * A new bitmap of [size] with this one drawn over all of it, smoothed. The filter reads 2 by 2 pixels, so shrinking past a
 * half in one go would skip pixels and break thin lines. It halves a side until less than that is left.
 */
fun Bitmap.resizedTo(size: ImageSize): Bitmap {
    var from = this
    try {
        while (true) {
            val width = if (from.width > size.width * 2) (from.width + 1) / 2 else size.width
            val height = if (from.height > size.height * 2) (from.height + 1) / 2 else size.height
            val next = from.drawnAt(width, height)
            if (from !== this) from.recycle()
            from = next
            if (from.width == size.width && from.height == size.height) return from
        }
    } catch (e: OutOfMemoryError) {
        if (from !== this) from.recycle()
        throw e
    }
}

private fun Bitmap.drawnAt(
    width: Int,
    height: Int,
): Bitmap {
    val target = createBitmap(width, height, Bitmap.Config.ARGB_8888, hasAlpha())
    Canvas(target).drawBitmap(this, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
    return target
}
