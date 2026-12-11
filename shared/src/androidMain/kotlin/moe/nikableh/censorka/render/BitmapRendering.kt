package moe.nikableh.censorka.render

import android.graphics.Bitmap
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.render.PixelTarget
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RenderMode
import moe.nikableh.censorka.domain.render.SmartFillColours

/**
 * Draws [document]'s redactions into [bitmap], which must be mutable ARGB_8888 holding the source in its own frame,
 * orientation applied, at any scale. The preview and export both call this.
 */
suspend fun RedactionRenderer.render(
    document: Document,
    bitmap: Bitmap,
    mode: RenderMode,
    smartFill: SmartFillColours,
) {
    require(bitmap.isMutable && bitmap.config == Bitmap.Config.ARGB_8888) { "Needs a mutable ARGB_8888 bitmap" }
    render(document, BitmapPixels(bitmap), mode, smartFill)
}

private class BitmapPixels(
    private val bitmap: Bitmap,
) : PixelTarget {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height

    override fun read(into: IntArray) = bitmap.getPixels(into, 0, width, 0, 0, width, height)

    override fun write(from: IntArray) = bitmap.setPixels(from, 0, width, 0, 0, width, height)
}
