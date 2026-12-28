package moe.nikableh.censorka.render

import android.graphics.Bitmap
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.render.LayerSources
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.PixelTarget
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RenderMode

/**
 * Draws [document]'s redactions into [bitmap], which must be mutable ARGB_8888 holding the source in its own frame,
 * orientation applied, at any scale. The preview and export both call this.
 */
suspend fun RedactionRenderer.render(
    document: Document,
    bitmap: Bitmap,
    mode: RenderMode,
    sources: LayerSources,
    blurMemory: Long = Long.MAX_VALUE,
) {
    require(bitmap.isMutable && bitmap.config == Bitmap.Config.ARGB_8888) { "Needs a mutable ARGB_8888 bitmap" }
    render(document, BitmapPixels(bitmap), mode, sources, blurMemory)
}

private class BitmapPixels(
    private val bitmap: Bitmap,
) : PixelTarget {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height

    override fun read(area: PixelRect): Pixels =
        Pixels(area.width, area.height).also {
            bitmap.getPixels(it.argb, 0, area.width, area.left, area.top, area.width, area.height)
        }

    override fun write(
        area: PixelRect,
        pixels: Pixels,
    ) = bitmap.setPixels(pixels.argb, 0, area.width, area.left, area.top, area.width, area.height)
}
