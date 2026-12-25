package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.geometry.TextBox
import moe.nikableh.censorka.domain.text.FontTraits
import okio.IOException

/**
 * Sizes and draws the letters of texts. Both come from one layout at one size, so a text fills its box alike in the
 * preview and the export.
 */
interface TextPainter {
    /** What [font] can show, or null when it is not on this phone. */
    fun traits(font: TextFont): FontTraits?

    fun measure(
        words: String,
        look: TextLook,
    ): TextBox

    /**
     * What [text] draws over [rect], in a buffer that starts at ([originX], [originY]) of the photo with [scale] pixels to
     * one of it. Clear where it draws nothing. When its font is gone, letters wider than their box are drawn smaller.
     */
    suspend fun draw(
        text: LayerShape.Text,
        rect: PixelRect,
        originX: Float,
        originY: Float,
        scale: Float,
    ): Pixels

    /** For documents that have no text. */
    object None : TextPainter {
        override fun traits(font: TextFont): FontTraits? = null

        override fun measure(
            words: String,
            look: TextLook,
        ): TextBox = throw IOException("No fonts")

        override suspend fun draw(
            text: LayerShape.Text,
            rect: PixelRect,
            originX: Float,
            originY: Float,
            scale: Float,
        ): Pixels = throw IOException("No fonts")
    }
}

/** The pixels of the layers that have their own. */
class LayerPictures(
    private val images: AddedImages = AddedImages.None,
    private val texts: TextPainter = TextPainter.None,
) {
    /** The colours of [picture] over [rect] of a buffer that starts at ([originX], [originY]) of the photo. */
    internal suspend fun sampled(
        picture: LayerShape.Framed,
        rect: PixelRect,
        originX: Float,
        originY: Float,
        scale: Float,
        live: Boolean,
    ): Pixels =
        when (picture) {
            is LayerShape.Image -> images.sampled(picture, rect, originX, originY, scale, live)
            is LayerShape.Text -> texts.draw(picture, rect, originX, originY, scale)
        }
}

/** Draws [picture] into this through its [mask] at [opacity], placed as [LayerPictures.sampled] says. */
internal suspend fun PixelTarget.drawPicture(
    pictures: LayerPictures,
    picture: LayerShape.Framed,
    mask: Mask,
    originX: Float,
    originY: Float,
    scale: Float,
    opacity: Float,
    live: Boolean,
) {
    val box = mask.box.intersect(PixelRect(0, 0, width, height))
    if (box.isEmpty || opacity <= 0f) return
    // In bands, so neither the photo nor an image as large as it has to fit in the heap whole
    for (band in box.bands()) {
        currentCoroutineContext().ensureActive()
        val colours = pictures.sampled(picture, band, originX, originY, scale, live)
        val pixels = read(band)
        for (y in band.top until band.bottom) {
            for (x in band.left until band.right) {
                val coverage = mask.at(x, y)
                if (coverage == 0) continue
                val index = band.indexOf(x, y)
                pixels.argb[index] = drawOver(pixels.argb[index], colours.argb[index], coverage * opacity / 255f)
            }
        }
        write(band, pixels)
    }
}
