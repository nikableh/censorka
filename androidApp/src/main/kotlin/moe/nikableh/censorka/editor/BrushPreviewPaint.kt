package moe.nikableh.censorka.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.get
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.latestRenders
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.EditorUiState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A patch reaches past the mark's box by its width over this on each side. So the mark can grow by a quarter octave
 * while the size slider moves, and the patch keeps showing until the next one lands.
 */
private const val PATCH_REACH = 8f

/**
 * The paint of the brush size preview. Blur and pixelate need a patch round [mark], its box in the output frame, made
 * off the main thread for the style and for the stroke width rounded to quarter octaves, so zooming does not remake it
 * on every frame. A stand-in shows until the first lands. [screenScale] is screen pixels per source pixel.
 */
@Composable
internal fun rememberBrushPreviewPaint(
    state: EditorUiState.Ready,
    images: EditorImages?,
    brushWidth: Float,
    pixels: EditorPixels,
    mark: Rect?,
    screenScale: Float,
): StrokePaint {
    val style = state.newLayerStyle
    val stand = StrokePaint.Solid(CensorkaTheme.colors.overlay.inkSoft)
    val wanted = effectInput(images?.redacted, style, brushWidth, state.document)
    val generations = remember { intArrayOf(0) }
    val generation = remember(wanted) { ++generations[0] }
    var patch by remember { mutableStateOf<MadePatch?>(null) }
    val needed = mark?.let { wanted?.previewArea(it) }
    val reach = mark?.let { wanted?.previewArea(it.inflate(it.width / PATCH_REACH)) }
    val covered = patch?.takeIf { it.frame == wanted?.frame && needed != null && it.area.contains(needed) }
    val request =
        if (wanted == null || reach == null || covered?.generation == generation) {
            null
        } else {
            PatchRequest(wanted, generation, reach, wanted.previewScale / screenScale)
        }
    val currentRequest by rememberUpdatedState(request)
    LaunchedEffect(pixels) {
        var previous: EffectInput? = null
        snapshotFlow { currentRequest }
            // A new size or strength lets a started patch land, so a slider is followed rather than waited out
            .latestRenders({ next -> (previous?.sameSource(next?.input) == true).also { previous = next?.input } }) { asked ->
                asked?.let { (input, generation, area, screenStep) ->
                    pixels
                        .brushPatch(input.under, input.style, input.reference, input.previewScale, area, screenStep)
                        ?.let { MadePatch(it, input.style is RedactionStyle.Pixelate, input.frame, generation) }
                }
            }.collect { made -> if (made != null) patch = made }
    }
    LaunchedEffect(wanted == null) { if (wanted == null) patch = null }
    return when (style) {
        is RedactionStyle.Solid -> StrokePaint.Solid(Color(OPAQUE or style.rgb))
        is RedactionStyle.Blur, is RedactionStyle.Pixelate -> covered?.paint() ?: stand
        RedactionStyle.SmartFill -> mark?.let { images?.colourAt(it, state.document) }?.let(StrokePaint::Solid) ?: stand
    }
}

/** The image's own colour in the middle of [mark], near what smart fill would take there. */
private fun EditorImages.colourAt(
    mark: Rect,
    document: Document,
): Color? {
    val bitmap = original.asAndroidBitmap()
    val scale = bitmap.width / outputSize(document.imageSize, document.transform).width.toFloat()
    val x = (mark.center.x * scale).toInt()
    val y = (mark.center.y * scale).toInt()
    return if (x in 0 until bitmap.width && y in 0 until bitmap.height) Color(bitmap[x, y]) else null
}

/**
 * What an effect of [style] over [under] needs, with [reference] rounded to quarter octaves so zooming and small
 * resizes do not remake it on every frame. Null for solid and smart fill, which need none.
 */
private fun effectInput(
    under: ImageBitmap?,
    style: RedactionStyle,
    reference: Float,
    document: Document,
): EffectInput? {
    if (under == null || (style !is RedactionStyle.Blur && style !is RedactionStyle.Pixelate)) return null
    val output = outputSize(document.imageSize, document.transform)
    return EffectInput(under, style, quarterOctave(reference), output, document.transform)
}

/** An effect of [style] over [under], a preview in the output frame, for a stroke [reference] source pixels wide. */
private data class EffectInput(
    val under: ImageBitmap,
    val style: RedactionStyle,
    val reference: Float,
    val output: ImageSize,
    val transform: ImageTransform,
) {
    /** What an effect made for this lines up with, though a later preview may hold newer edits. */
    val frame: EffectFrame get() = EffectFrame(transform, under.width, under.height)

    /** Preview pixels per output pixel. */
    val previewScale: Float get() = output.scaleTo(under.width, under.height)

    fun sameSource(other: EffectInput?): Boolean = other != null && under === other.under && style.kind == other.style.kind

    /** The preview's pixels under [rect] in the output frame, or null when none are. */
    fun previewArea(rect: Rect): PixelRect? {
        val left = floor(rect.left * previewScale).toInt()
        val top = floor(rect.top * previewScale).toInt()
        val area =
            PixelRect(left, top, ceil(rect.right * previewScale).toInt() - left, ceil(rect.bottom * previewScale).toInt() - top)
                .intersect(PixelRect(0, 0, under.width, under.height))
        return area.takeUnless { it.isEmpty }
    }
}

private data class PatchRequest(
    val input: EffectInput,
    val generation: Int,
    val area: PixelRect,
    val screenStep: Float,
)

private data class EffectFrame(
    val transform: ImageTransform,
    val width: Int,
    val height: Int,
)

/** A landed patch, kept without its preview so the old preview can go once a new one arrives. */
private class MadePatch(
    private val made: EffectPatch,
    private val pixelated: Boolean,
    val frame: EffectFrame,
    val generation: Int,
) {
    val area: PixelRect get() = made.area

    fun paint() =
        StrokePaint.Effect(made.image, pixelated, IntSize(frame.width, frame.height), IntRect(area.left, area.top, area.right, area.bottom))
}

private fun quarterOctave(width: Float): Float = 2f.pow((log2(width.coerceAtLeast(1f)) * 4).roundToInt() / 4f)

private const val OPAQUE = 0xFF000000.toInt()
