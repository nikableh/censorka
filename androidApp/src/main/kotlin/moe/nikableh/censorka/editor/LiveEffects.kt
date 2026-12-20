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
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.inStyle
import moe.nikableh.censorka.domain.document.styles
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.geometry.isHit
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.shownBounds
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

/** The paint a stroke in progress shows, and the one the brush size preview shows. */
internal class BrushPaints(
    val live: LivePaint,
    val preview: LivePaint,
)

/**
 * The paints of a new stroke and of the brush size preview. Blur and pixelate need an effect image of the whole
 * preview, made off the main thread for the style and for the stroke width rounded to quarter octaves, so zooming does
 * not remake it on every frame. That takes hundreds of milliseconds, so the size preview also gets a patch round
 * [mark], its box in the output frame, which takes milliseconds. [screenScale] is screen pixels per source
 * pixel.
 */
@Composable
internal fun rememberBrushPaints(
    state: EditorUiState.Ready,
    images: EditorImages?,
    brushWidth: Float,
    pixels: EditorPixels,
    mark: Rect?,
    screenScale: Float,
): BrushPaints {
    val style = state.newLayerStyle
    val stand = CensorkaTheme.colors.overlay.inkSoft
    val wanted = effectInput(images?.redacted, style, brushWidth, state.document)
    val request = rememberEffectRequest(wanted)
    val generation = request?.generation
    val whole = rememberWholeEffect(request, pixels)
    var patch by remember { mutableStateOf<MadeEffect?>(null) }
    val frame = wanted?.frame
    val needed = mark?.let { wanted?.previewArea(it) }
    val reach = mark?.let { wanted?.previewArea(it.inflate(it.width / PATCH_REACH)) }
    val covered = patch?.takeIf { it.frame == frame && needed != null && it.area?.contains(needed) == true }
    val patchRequest =
        if (request == null || reach == null || whole?.generation == generation || covered?.generation == generation) {
            null
        } else {
            PatchRequest(request, reach, request.input.previewScale / screenScale)
        }
    val currentPatchRequest by rememberUpdatedState(patchRequest)
    LaunchedEffect(pixels) {
        val finishes = sameSourceAsBefore()
        snapshotFlow { currentPatchRequest }
            .latestRenders({ finishes(it?.request?.input) }) { asked ->
                asked?.let { (request, area, screenStep) ->
                    val input = request.input
                    pixels
                        .brushPatch(input.under, input.style, input.reference, input.previewScale, area, screenStep)
                        ?.let { MadeEffect(it.image, input, request.generation, it.area) }
                }
            }.collect { made -> if (made != null) patch = made }
    }
    LaunchedEffect(wanted == null) { if (wanted == null) patch = null }
    val shownWhole = whole?.takeIf { it.frame == frame }
    // On a tie the whole effect wins, since it is exact and also covers strokes
    val shownPreview = listOfNotNull(shownWhole, covered).maxByOrNull { it.generation * 2 + if (it.area == null) 1 else 0 }
    return when (style) {
        is RedactionStyle.Solid -> {
            LivePaint.Fixed(StrokePaint.Solid(Color(OPAQUE or style.rgb))).let { BrushPaints(it, it) }
        }

        is RedactionStyle.Blur, is RedactionStyle.Pixelate -> {
            BrushPaints(
                LivePaint.Fixed(shownWhole?.paint() ?: StrokePaint.Pending(stand)),
                LivePaint.Fixed(shownPreview?.paint() ?: StrokePaint.Pending(stand)),
            )
        }

        RedactionStyle.SmartFill -> {
            LivePaint.SmartFill(images?.original, stand).let { BrushPaints(it, it) }
        }
    }
}

/** The selected layer when [images] hold a render without it, the one a drag of it draws over. */
internal fun EditorImages?.draggedLayer(
    document: Document,
    selected: LayerId?,
): Layer? = this?.withoutLayerId?.takeIf { it == selected }?.let(document::layer)

/** How one style of a layer being dragged fills, given the whole shape the drag has taken the layer to. */
fun interface LayerPaint {
    fun at(shape: LayerShape): StrokePaint
}

/**
 * How [layer], the [draggedLayer], shows while a drag moves or resizes it: in its own style, with blur and pixelate as
 * patches of the render without it, made as the renderer makes them, so the canvas shows what the preview will. A
 * patch is asked for as soon as that render lands, before any drag, and again for each new shape, one at a time. Until
 * the next lands, a move carries the last one along. Until the first lands, the stand-in shows. [screenScale] is screen
 * pixels per source pixel.
 */
@Composable
internal fun rememberLayerPaints(
    images: EditorImages?,
    layer: Layer?,
    document: Document,
    editState: CanvasEditState,
    pixels: EditorPixels,
    screenScale: Float,
): Map<RedactionStyle, LayerPaint> {
    val stand = CensorkaTheme.colors.overlay.inkSoft
    val without = images?.withoutLayer
    // One patch of the dragged layer is made at a time, so a second blur or pixelate style in it shows the stand-in
    val effect = layer?.shape?.styles?.firstOrNull { it.drawsAnEffect }
    val ask =
        if (without != null && layer != null && effect != null) {
            val previewScale = without.width / outputSize(document.imageSize, document.transform).width.toFloat()
            LayerPatchAsk(without, layer, effect, document.imageSize, document.transform, previewScale / screenScale)
        } else {
            null
        }
    val currentAsk by rememberUpdatedState(ask)
    var patch by remember { mutableStateOf<LayerPatch?>(null) }
    LaunchedEffect(pixels) {
        var previous: LayerPatchRequest? = null
        snapshotFlow {
            currentAsk?.let { asked ->
                val id = asked.layer.id
                val live = editState.layer?.takeIf { it.id == id } ?: editState.committedLayer?.layer?.takeIf { it.id == id }
                (live?.shape ?: asked.layer.shape).inStyle(asked.style)?.let { LayerPatchRequest(asked, it) }
            }
        }.latestRenders({ next -> (previous?.sameSource(next) == true).also { previous = next } }) { asked ->
            asked?.let { (ask, shape) ->
                pixels
                    .layerPatch(ask.without, ask.style, shape, ask.imageSize, ask.transform, ask.screenStep)
                    ?.let { LayerPatch(it, shape, ask) }
            }
        }.collect { patch = it }
    }
    val shown = patch?.takeIf { it.ask.without === without && it.ask.layer.id == layer?.id && it.ask.style.kind == effect?.kind }
    val pending = StrokePaint.Pending(stand)
    return layer?.shape?.styles.orEmpty().associateWith { style ->
        when (style) {
            is RedactionStyle.Solid -> {
                val solid = StrokePaint.Solid(Color(OPAQUE or style.rgb))
                LayerPaint { solid }
            }

            is RedactionStyle.Blur, is RedactionStyle.Pixelate -> {
                val made = shown?.takeIf { style == effect }
                LayerPaint { shape -> shape.inStyle(style)?.let { made?.paintAt(it) } ?: pending }
            }

            RedactionStyle.SmartFill -> {
                val fill = LivePaint.SmartFill(images?.original, stand)
                LayerPaint { shape -> fill.resolve(shape.inStyle(style)?.samplePoints().orEmpty(), document.imageSize, document.transform) }
            }
        }
    }
}

/** What a [LayerPatch] is made for, but the shape of [style] in the layer, which follows the drag. */
private data class LayerPatchAsk(
    val without: ImageBitmap,
    val layer: Layer,
    val style: RedactionStyle,
    val imageSize: ImageSize,
    val transform: ImageTransform,
    val screenStep: Float,
)

private data class LayerPatchRequest(
    val ask: LayerPatchAsk,
    val shape: LayerShape,
) {
    /** A new shape, zoom or strength lets the running patch land. Another layer, preview or kind cancels it. */
    fun sameSource(other: LayerPatchRequest?): Boolean =
        other != null &&
            ask.without === other.ask.without &&
            ask.layer.id == other.ask.layer.id &&
            ask.style.kind == other.ask.style.kind &&
            ask.transform == other.ask.transform
}

/** A landed patch of the dragged layer's [LayerPatchAsk.style] part at [shape]. */
private class LayerPatch(
    val made: EffectPatch,
    val shape: LayerShape,
    val ask: LayerPatchAsk,
) {
    /**
     * The patch inside [live]. Until the patch for [live] lands, the last one moves and stretches from its shape's box
     * to [live]'s.
     */
    fun paintAt(live: LayerShape): StrokePaint.Effect {
        val frame = IntSize(ask.without.width, ask.without.height)
        val area = made.area
        val from = shape.shownBounds(ask.imageSize, ask.transform)
        val to = live.shownBounds(ask.imageSize, ask.transform)
        val placed =
            if (from == null || to == null || from.width <= 0f || from.height <= 0f) {
                IntRect(area.left, area.top, area.right, area.bottom)
            } else {
                val scale = ask.without.width / outputSize(ask.imageSize, ask.transform).width.toFloat()
                val sx = to.width / from.width
                val sy = to.height / from.height

                fun x(at: Int): Int = ((to.left + (at / scale - from.left) * sx) * scale).roundToInt()

                fun y(at: Int): Int = ((to.top + (at / scale - from.top) * sy) * scale).roundToInt()
                IntRect(x(area.left), y(area.top), x(area.right), y(area.bottom))
            }
        return StrokePaint.Effect(made.image, ask.style is RedactionStyle.Pixelate, frame, placed)
    }
}

private val RedactionStyle.drawsAnEffect: Boolean get() = this is RedactionStyle.Blur || this is RedactionStyle.Pixelate

/**
 * Points of the source that [LivePaint.resolve] samples for smart fill: a stroke's own points, or a grid of up to
 * [SAMPLE_GRID] by [SAMPLE_GRID] points inside a region.
 */
internal fun LayerShape.samplePoints(): List<Point> =
    when (this) {
        is LayerShape.Stroke -> {
            paths.flatMap { it.points }
        }

        is LayerShape.Region -> {
            val box = bounds()
            if (box == null) {
                emptyList()
            } else {
                (0 until SAMPLE_GRID * SAMPLE_GRID)
                    .map { i ->
                        Point(
                            box.left + box.width * (i % SAMPLE_GRID + 0.5f) / SAMPLE_GRID,
                            box.top + box.height * (i / SAMPLE_GRID + 0.5f) / SAMPLE_GRID,
                        )
                    }.filter { isHit(it, 0f) }
            }
        }
    }

/**
 * What an effect of [style] over [under] needs, with [reference] rounded to quarter octaves so zooming and small
 * resizes do not remake it on every frame. Null for solid and smart fill, which need none.
 */
internal fun effectInput(
    under: ImageBitmap?,
    style: RedactionStyle,
    reference: Float,
    document: Document,
): EffectInput? {
    if (under == null || (style !is RedactionStyle.Blur && style !is RedactionStyle.Pixelate)) return null
    val outputWidth = outputSize(document.imageSize, document.transform).width
    return EffectInput(under, style, quarterOctave(reference), outputWidth, document.transform)
}

/** Numbers each new [wanted], so whichever effect was asked for last can win over an older one. */
@Composable
internal fun rememberEffectRequest(wanted: EffectInput?): EffectRequest? {
    val generations = remember { intArrayOf(0) }
    val generation = remember(wanted) { ++generations[0] }
    return wanted?.let { EffectRequest(it, generation) }
}

/**
 * The last effect of the whole image that landed for [request], made one at a time. A new reference size or strength
 * lets a started effect land, so a slider or a resize is followed rather than waited out. A new image or kind cancels
 * it. Either way the last effect stays until the next one lands, and a null [request] drops it.
 */
@Composable
internal fun rememberWholeEffect(
    request: EffectRequest?,
    pixels: EditorPixels,
): MadeEffect? {
    val currentRequest by rememberUpdatedState(request)
    var whole by remember { mutableStateOf<MadeEffect?>(null) }
    LaunchedEffect(pixels) {
        val finishes = sameSourceAsBefore()
        snapshotFlow { currentRequest }
            .latestRenders({ finishes(it?.input) }) { asked ->
                asked?.let { (input) ->
                    pixels
                        .effect(input.under, input.style, input.reference, input.previewScale)
                        ?.let { MadeEffect(it, input, asked.generation) }
                }
            }.collect { whole = it }
    }
    return whole
}

/** An effect of [style] over [under], a preview in the output frame, for a reference size of [reference] source pixels. */
internal data class EffectInput(
    val under: ImageBitmap,
    val style: RedactionStyle,
    val reference: Float,
    val outputWidth: Int,
    val transform: ImageTransform,
) {
    /** What an effect made for this lines up with, though a later preview may hold newer edits. */
    val frame: EffectFrame get() = EffectFrame(transform, under.width, under.height)

    /** Preview pixels per output pixel. */
    val previewScale: Float get() = under.width / outputWidth.toFloat()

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

internal data class EffectRequest(
    val input: EffectInput,
    val generation: Int,
)

private data class PatchRequest(
    val request: EffectRequest,
    val area: PixelRect,
    val screenStep: Float,
)

/** Lets a running effect land when the next one differs only in reference size or strength, as [latestRenders] asks. */
private fun sameSourceAsBefore(): (EffectInput?) -> Boolean {
    var previous: EffectInput? = null
    return { next -> (previous?.sameSource(next) == true).also { previous = next } }
}

internal data class EffectFrame(
    val transform: ImageTransform,
    val width: Int,
    val height: Int,
)

/**
 * A landed effect, kept without its preview so the old preview can go once a new one arrives. [area] is the patch it
 * covers in the preview's pixels, or null for the whole preview.
 */
internal class MadeEffect(
    val image: ImageBitmap,
    val pixelated: Boolean,
    val frame: EffectFrame,
    val generation: Int,
    val area: PixelRect? = null,
) {
    constructor(image: ImageBitmap, input: EffectInput, generation: Int, area: PixelRect? = null) :
        this(image, input.style is RedactionStyle.Pixelate, input.frame, generation, area)

    fun paint(): StrokePaint.Effect =
        if (area == null) {
            StrokePaint.Effect(image, pixelated)
        } else {
            StrokePaint.Effect(image, pixelated, IntSize(frame.width, frame.height), IntRect(area.left, area.top, area.right, area.bottom))
        }
}

internal fun quarterOctave(width: Float): Float = 2f.pow((log2(width.coerceAtLeast(1f)) * 4).roundToInt() / 4f)

internal fun LivePaint.resolveForLoupe(points: List<Point>): StrokePaint =
    when (this) {
        is LivePaint.Fixed -> paint
        is LivePaint.SmartFill -> StrokePaint.Pending(fallback)
    }

private const val OPAQUE = 0xFF000000.toInt()

// 64 points, as many as a stroke's median takes
private const val SAMPLE_GRID = 8
