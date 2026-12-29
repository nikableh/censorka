package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.setFrom
import androidx.core.graphics.scale
import androidx.core.graphics.withMatrix
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.mapLatest
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.draw
import moe.nikableh.censorka.domain.document.styles
import moe.nikableh.censorka.domain.geometry.Affine
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.geometry.warpTo
import moe.nikableh.censorka.domain.render.HeldRender
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.latestRenders
import moe.nikableh.censorka.render.drawCoverage
import moe.nikableh.censorka.render.maskBitmap
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** What the canvas draws over the preview until a preview of the newest document lands. */
sealed interface LiveLook

/** [layer] of [document], which a finger is [moving] or may grab next. */
internal data class Held(
    val document: Document,
    val layer: LayerId,
    val moving: Boolean,
)

/**
 * The layer the canvas draws itself: the one that [shown] has otherwise than the ViewModel's document, or the one the
 * next touch would move. With Select that is the area it would draw, which has no shape yet. Null with any other tool,
 * and for a group that moves, which goes through [rememberLivePatch].
 */
internal fun EditorUiState.Ready.heldLayer(shown: Document): Held? {
    if (tool != EditorTool.Select && tool != EditorTool.Pointer) return null
    val changed = shown.layers.filter { document.layer(it.id) != it }
    if (changed.isNotEmpty()) return changed.singleOrNull()?.let { Held(shown, it.id, moving = true) }
    if (tool == EditorTool.Pointer) {
        val layer = selection.layer?.takeIf { it.edit == Availability.Available } ?: return null
        return Held(shown, layer.id, moving = false)
    }
    val size = document.imageSize
    val whole = RegionPrimitive.Rectangle(Point(size.width / 2f, size.height / 2f), size.width.toFloat(), size.height.toFloat())
    val next = shown.draw(areaShape(whole), current) ?: return null
    val document = next.document.updateLayer(next.layer.id) { it.copy(shape = LayerShape.Region(emptyList(), newLayerStyle)) }
    return Held(document, next.layer.id, moving = false)
}

/**
 * The picture taken apart round the layer [held], made over [images]. It shows any document that differs from [document]
 * in that layer alone, with the layer where that document has it, so its pixels keep up with its outline whatever a
 * render takes.
 */
class HeldLook internal constructor(
    internal val images: EditorImages,
    internal val document: Document,
    internal val held: LayerId,
    internal val render: HeldRender,
    internal val under: LivePatch?,
    internal val near: LivePatch?,
    internal val fill: LivePatch?,
    internal val over: LivePatch?,
    internal val overHere: LivePatch?,
    /** The redacted preview a few dozen pixels wide, which fills a new area until its first render lands. */
    internal val standIn: ImageBitmap,
) {
    private val others = document.layers.filter { it.id != held }
    private val styles = document.layer(held)?.shape?.styles

    internal fun shows(target: Document): Boolean {
        val at = target.layers.indexOfFirst { it.id == held }
        return at >= 0 && !target.layers[at].hidden && target.layers[at].shape.styles == styles &&
            at == document.layers.indexOfFirst { it.id == held } &&
            target.framedAs(document) && target.layers.filter { it.id != held } == others
    }
}

/** [look] with its layer as [layer] has it. */
class HeldFrame internal constructor(
    internal val look: HeldLook,
    internal val layer: Layer,
) : LiveLook

/** [kept]'s images of the layers that did not change are used again, and its stand-in while [images] are the same. */
internal fun HeldRender.toHeldLook(
    images: EditorImages,
    document: Document,
    held: LayerId,
    kept: HeldLook?,
): HeldLook {
    val size = document.imageSize
    val same = kept?.takeIf { it.render.rest === rest }
    return HeldLook(
        images = images,
        document = document,
        held = held,
        render = this,
        under = if (same != null) same.under else rest.under?.toLivePatch(size),
        near = near?.toLivePatch(size),
        fill = fill?.toLivePatch(size),
        over = if (same != null) same.over else rest.over?.toLivePatch(size),
        overHere = over?.toLivePatch(size),
        standIn = kept?.takeIf { it.images.redacted === images.redacted }?.standIn ?: images.redacted.shrunk(),
    )
}

private fun ImageBitmap.shrunk(): ImageBitmap {
    var bitmap = asAndroidBitmap()
    // Halving at a time keeps each filtered pixel an average of all it covers
    while (max(bitmap.width, bitmap.height) > STAND_IN_SIDE) {
        bitmap = bitmap.scale(max(1, bitmap.width / 2), max(1, bitmap.height / 2))
    }
    return bitmap.asImageBitmap()
}

/**
 * What to draw over the preview so the canvas shows [target] before a preview of it lands. A layer or area the finger
 * drags is drawn where it is in this very frame, from its last render, and settles on the exact picture with the next.
 * It is rendered once when it is only [held] and not moving, so the first frame of a drag has it. Anything else, such as
 * a brush stroke or a slider, shows once its patch lands, see [rememberLivePatch].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Composable
internal fun rememberLiveLook(
    images: EditorImages?,
    target: Document?,
    held: Held?,
    visible: PixelRect,
    screenScale: Float,
    pixels: EditorPixels,
): LiveLook? {
    val ask =
        if (images == null || target == null || held == null || !held.document.framedAs(images.document)) {
            null
        } else {
            HeldAsk(images, held, visible, screenScale)
        }
    val currentAsk by rememberUpdatedState(ask)
    var look by remember { mutableStateOf<HeldLook?>(null) }
    LaunchedEffect(pixels) {
        snapshotFlow { currentAsk }
            .mapLatest {
                // Not for every step of a zoom or a slider
                if (it?.held?.moving == false) delay(PREPARE_AFTER_MS)
                it
            }.latestRenders({ true }) { asked ->
                asked?.let { pixels.heldLook(it.images, it.held.document, it.held.layer, it.visible, it.screenScale, look) ?: look }
            }.collect { look = it }
    }
    // What was last drawn this way, kept until a patch or a preview can take over from it
    val last = remember { LastShown() }
    val outdated = images != null && target != null && target != images.document
    val fits =
        if (outdated && (held?.moving == true || target == last.document)) {
            listOfNotNull(look, last.look).find { it.shows(target!!) }
        } else {
            null
        }
    val patch = rememberLivePatch(images, target.takeIf { fits == null }, visible, screenScale, pixels)
    when {
        fits != null -> last.show(fits, target)
        !outdated || patch != null -> last.show(null, null)
    }
    val shown = last.look ?: return patch
    return HeldFrame(shown, last.document!!.layer(shown.held)!!)
}

private class LastShown {
    var look: HeldLook? = null
        private set
    var document: Document? = null
        private set

    fun show(
        look: HeldLook?,
        document: Document?,
    ) {
        this.look = look
        this.document = document
    }
}

private data class HeldAsk(
    val images: EditorImages,
    val held: Held,
    val visible: PixelRect,
    val screenScale: Float,
)

/** Draws [frame] over its own preview, each part where [sourceToScreen] puts it. */
internal fun DrawScope.drawHeldFrame(
    frame: HeldFrame,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
    previewPixel: Float,
) {
    val look = frame.look
    look.under?.let { drawLivePatch(it, sourceToScreen, previewPixel) }
    look.near?.let { near ->
        // An opaque layer covers what is under it anyway
        if (frame.layer.previewOpacity >= 1f) {
            drawLivePatch(near, sourceToScreen, previewPixel)
        } else {
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.inLayer(onScreen(near.area, sourceToScreen) ?: return@drawIntoCanvas, Paint()) {
                    drawLivePatch(near, sourceToScreen, previewPixel)
                    drawOutline(frame, sourceToScreen, previewPixel, takeAway) {}
                }
            }
        }
    }
    drawHeldLayer(frame, sourceToScreen, outputSize, outputToScreen, previewPixel)
    val over = look.over ?: return
    val here = look.overHere
    if (here == null) {
        drawLivePatch(over, sourceToScreen, previewPixel)
        return
    }
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        native.inLayer(RectF(0f, 0f, size.width, size.height), Paint()) {
            drawLivePatch(over, sourceToScreen, previewPixel)
            native.withMatrix(sourceToScreen.toAndroid()) {
                drawRect(here.area.left, here.area.top, here.area.right, here.area.bottom, clear)
            }
            drawLivePatch(here, sourceToScreen, previewPixel)
        }
    }
}

/**
 * The layer's colours inside its outline, which is drawn anew in every frame. Where the preview shows its pixels as
 * squares the outline runs along them, as it will after the lift.
 */
private fun DrawScope.drawHeldLayer(
    frame: HeldFrame,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
    previewPixel: Float,
) {
    val shape = frame.layer.shape
    val opacity = Paint().apply { alpha = (frame.layer.previewOpacity.coerceIn(0f, 1f) * 255f + 0.5f).toInt() }
    val colours = Paint().apply { blendMode = BlendMode.SRC_IN }
    val solid = shape.styles.singleOrNull() as? RedactionStyle.Solid
    if (solid != null) {
        colours.color = OPAQUE or solid.rgb
    } else {
        colours.shader = frame.look.shader(shape, sourceToScreen, outputSize, outputToScreen)
    }
    // The stand-in is a few dozen pixels wide, so it is always smooth
    colours.isFilterBitmap = frame.look.fill?.filter(sourceToScreen, previewPixel) != FilterQuality.None
    drawOutline(frame, sourceToScreen, previewPixel, opacity) { box -> drawRect(box, colours) }
}

/** What the layer covers, in a canvas layer of its own that [colour] can draw over and that lands with [paint]. */
private fun DrawScope.drawOutline(
    frame: HeldFrame,
    sourceToScreen: Matrix,
    previewPixel: Float,
    paint: Paint,
    colour: Canvas.(RectF) -> Unit,
) {
    val shape = frame.layer.shape
    val bounds = shape.bounds() ?: return
    val toScreen = sourceToScreen.toAndroid()
    val sharp = zoomFilter(sourceToScreen, previewPixel) == FilterQuality.None
    // A covered pixel reaches past the outline by up to half its size
    val reach = 1f + if (sharp) toScreen.mapRadius(previewPixel) else 0f
    val box = onScreen(Rect(bounds.left, bounds.top, bounds.right, bounds.bottom), sourceToScreen, reach) ?: return
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        native.inLayer(box, paint) {
            native.withMatrix(toScreen) {
                if (sharp) {
                    drawPixels(shape, frame.look, visibleSource(this@drawOutline.size, sourceToScreen))
                } else {
                    drawCoverage(this, shape, toScreen.mapRadius(1f))
                }
            }
            native.colour(box)
        }
    }
}

/** Where [area] of the source lies on the screen, with [reach] pixels round it. Null when that is past its edges. */
private fun DrawScope.onScreen(
    area: Rect,
    sourceToScreen: Matrix,
    reach: Float = 1f,
): RectF? {
    val box = sourceToScreen.map(area).inflate(reach).intersect(Rect(0f, 0f, size.width, size.height))
    return if (box.isEmpty) null else RectF(box.left, box.top, box.right, box.bottom)
}

/** What [shape] covers of the pixels [look] was rendered in, those in the [visible] part of the source. */
private fun Canvas.drawPixels(
    shape: LayerShape,
    look: HeldLook,
    visible: PixelRect,
) {
    val source = look.document.imageSize
    val frame = look.render.rest.frame
    val scale = source.scaleTo(frame.width, frame.height)
    val left = floor(visible.left * scale).toInt()
    val top = floor(visible.top * scale).toInt()
    val within = PixelRect(left, top, ceil(visible.right * scale).toInt() - left, ceil(visible.bottom * scale).toInt() - top)
    val mask = maskBitmap(shape, scale, within.intersect(PixelRect(0, 0, frame.width, frame.height))) ?: return
    scale(source.width / frame.width.toFloat(), source.height / frame.height.toFloat())
    drawBitmap(mask.bitmap, mask.left.toFloat(), mask.top.toFloat(), unfiltered)
}

private fun HeldLook.shader(
    shape: LayerShape,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
): Shader {
    val image = fill?.image ?: standIn
    val place = android.graphics.Matrix()
    if (fill == null) {
        place.setScale(outputSize.width / image.width.toFloat(), outputSize.height / image.height.toFloat())
        place.postConcat(outputToScreen.toAndroid())
    } else {
        place.setScale(fill.area.width / image.width, fill.area.height / image.height)
        place.postTranslate(fill.area.left, fill.area.top)
        if (!render.fillStays) place.postConcat(render.shape.warpTo(shape).toAndroid())
        place.postConcat(sourceToScreen.toAndroid())
    }
    return ImageShader(image, TileMode.Clamp, TileMode.Clamp).apply { setLocalMatrix(place) }
}

private inline fun Canvas.inLayer(
    box: RectF,
    paint: Paint,
    draw: () -> Unit,
) {
    val saved = saveLayer(box, paint)
    draw()
    restoreToCount(saved)
}

private fun Matrix.toAndroid() = android.graphics.Matrix().also { it.setFrom(this) }

private fun Affine.toAndroid() = android.graphics.Matrix().also { it.setValues(floatArrayOf(xx, xy, dx, yx, yy, dy, 0f, 0f, 1f)) }

private val unfiltered = Paint().apply { isFilterBitmap = false }
private val clear = Paint().apply { blendMode = BlendMode.CLEAR }
private val takeAway = Paint().apply { blendMode = BlendMode.DST_OUT }

private const val OPAQUE = 0xFF shl 24
private const val STAND_IN_SIDE = 48
private const val PREPARE_AFTER_MS = 100L
