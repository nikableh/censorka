package moe.nikableh.censorka.domain.render

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.platform.AppDispatchers

/** Pixels held by the platform, such as a bitmap, read and written as 0xAARRGGBB rows. */
interface PixelTarget {
    val width: Int
    val height: Int

    fun read(into: IntArray)

    fun write(from: IntArray)
}

enum class RenderMode {
    /** The editor. Layers draw at their preview opacity. */
    Preview,

    /** The exported file. Every layer draws fully opaque. */
    Export,
}

/**
 * Draws a document's redactions onto its source pixels. The editor preview and export both come through here, so a
 * layer that looks covered in the editor is covered in the file.
 *
 * The pixels are in the source frame, orientation applied, at any scale: a preview downsampled to a quarter passes a
 * buffer a quarter of [Document.imageSize]. Blur and pixelate strengths are worked out in image pixels and scaled
 * with it. The image transform (crop, straighten, turns, flips) is applied afterwards by the caller.
 */
@Inject
class RedactionRenderer(
    private val rasterizer: MaskRasterizer,
    private val dispatchers: AppDispatchers,
) {
    /** Reads [target], draws every visible layer into it and writes it back, all on the compute dispatcher. */
    suspend fun render(
        document: Document,
        target: PixelTarget,
        mode: RenderMode,
    ) = withContext(dispatchers.compute) {
        val pixels = Pixels(target.width, target.height)
        target.read(pixels.argb)
        render(document, pixels, mode)
        target.write(pixels.argb)
    }

    /** Draws every visible layer, bottom first, into [pixels] in place. */
    suspend fun render(
        document: Document,
        pixels: Pixels,
        mode: RenderMode,
    ) = withContext(dispatchers.compute) {
        if (document.imageSize.width <= 0 || pixels.width == 0 || pixels.height == 0) return@withContext
        val scale = pixels.width.toFloat() / document.imageSize.width
        val layers = document.layers.filterNot { it.hidden }
        // Smart fill reads the source as it was, not the layers drawn under it
        val fills =
            layers.filter { it.style is RedactionStyle.SmartFill }.associate { layer ->
                ensureActive()
                layer.id to rasterizer.rasterize(layer.shape, scale, pixels.width, pixels.height)?.let { medianColour(pixels, it) }
            }
        for (layer in layers) {
            ensureActive()
            val mask = rasterizer.rasterize(layer.shape, scale, pixels.width, pixels.height) ?: continue
            val opacity = if (mode == RenderMode.Preview) layer.previewOpacity.coerceIn(0f, 1f) else 1f
            draw(layer, pixels, mask, scale, opacity, fills)
        }
    }

    private fun draw(
        layer: Layer,
        pixels: Pixels,
        mask: Mask,
        scale: Float,
        opacity: Float,
        fills: Map<LayerId, Int?>,
    ) {
        when (val style = layer.style) {
            is RedactionStyle.Solid -> {
                fillSolid(pixels, mask, style.rgb, opacity)
            }

            is RedactionStyle.SmartFill -> {
                fills[layer.id]?.let { fillSolid(pixels, mask, it, opacity) }
            }

            is RedactionStyle.Blur -> {
                blur(pixels, mask, StrengthFloor.blurSigma(layer.shape, style.strength) * scale, opacity)
            }

            is RedactionStyle.Pixelate -> {
                val corner = layer.bounds() ?: return
                val block = StrengthFloor.pixelateBlock(layer.shape, style.strength) * scale
                pixelate(pixels, mask, block, corner.left * scale, corner.top * scale, opacity)
            }
        }
    }
}
