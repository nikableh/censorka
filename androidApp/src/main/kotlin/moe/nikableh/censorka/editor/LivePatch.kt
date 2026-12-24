package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlinx.coroutines.delay
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.RenderedChange
import moe.nikableh.censorka.domain.render.latestRenders
import kotlin.math.ceil
import kotlin.math.floor

/**
 * An edit the finger finished and handed to the ViewModel. The canvas shows [document] while the ViewModel's document
 * is still [over], so the edit does not blink out before it is recorded. [turned] is how far it turned a layer, in degrees
 * clockwise in source pixels.
 */
class CommittedEdit(
    val document: Document,
    val over: Document,
    val turned: Float = 0f,
)

/** The document the canvas shows: [live] while a finger draws or drags, else the ViewModel's [recorded]. */
@Composable
internal fun shownDocument(
    recorded: Document,
    live: Document?,
    editState: CanvasEditState,
): Document {
    val committed = editState.committed
    LaunchedEffect(committed, recorded) {
        // A refused edit changes nothing in the ViewModel, so it gives way after a while
        if (committed?.over == recorded) delay(COMMITTED_TIMEOUT_MS)
        editState.committed = null
    }
    return live ?: committed?.takeIf { it.over == recorded }?.document ?: recorded
}

/**
 * Part of the image as a newer document shows it, [image] over [area] in source pixels. It is transparent where that
 * document changes nothing.
 */
class LivePatch(
    val image: ImageBitmap,
    val area: Rect,
) : LiveLook

internal fun RenderedChange.toLivePatch(imageSize: ImageSize): LivePatch {
    val x = imageSize.width.toFloat() / frame.width
    val y = imageSize.height.toFloat() / frame.height
    return LivePatch(
        Bitmap.createBitmap(pixels.argb, pixels.width, pixels.height, Bitmap.Config.ARGB_8888).asImageBitmap(),
        Rect(area.left * x, area.top * y, area.right * x, area.bottom * y),
    )
}

/**
 * What to draw over [images] so the canvas shows [target], the document with the shape under the finger in it, before
 * the preview of it lands. The renderer that makes the preview makes this too, for the changed part alone, one render at
 * a time. The last patch stays until the next lands, over a newer preview as well, and goes once the preview shows
 * [target]. [visible] is the part of the image on screen in source pixels, and [screenScale] screen pixels per source
 * pixel. [rememberLiveLook] draws a layer that is being dragged without waiting for one.
 */
@Composable
internal fun rememberLivePatch(
    images: EditorImages?,
    target: Document?,
    visible: PixelRect,
    screenScale: Float,
    pixels: EditorPixels,
): LivePatch? {
    val ask =
        if (images == null || target == null || !target.framedAs(images.document) || target == images.document) {
            null
        } else {
            LiveAsk(images.document, target, visible, screenScale)
        }
    val currentAsk by rememberUpdatedState(ask)
    var patch by remember { mutableStateOf<LivePatch?>(null) }
    LaunchedEffect(pixels) {
        snapshotFlow { currentAsk }
            .latestRenders({ it != null }) { asked -> asked?.let { pixels.livePatch(it.from, it.to, it.visible, it.screenScale) } }
            .collect { patch = it }
    }
    return patch.takeIf { ask != null }
}

private data class LiveAsk(
    val from: Document,
    val to: Document,
    val visible: PixelRect,
    val screenScale: Float,
)

/**
 * How to draw this patch over a preview whose pixels are [previewPixel] source pixels wide: as the preview, or smooth
 * when a large change was rendered at a half or a quarter of its size, whose pixels would show as blocks.
 */
internal fun LivePatch.filter(
    sourceToScreen: Matrix,
    previewPixel: Float,
): FilterQuality = if (area.width / image.width > previewPixel * COARSER) FilterQuality.Low else zoomFilter(sourceToScreen, previewPixel)

/** Draws [patch] where [sourceToScreen] puts its part of the image, over a preview as [filter] says. */
fun DrawScope.drawLivePatch(
    patch: LivePatch,
    sourceToScreen: Matrix,
    previewPixel: Float,
) = withTransform({
    transform(sourceToScreen)
    translate(patch.area.left, patch.area.top)
    scale(patch.area.width / patch.image.width, patch.area.height / patch.image.height, Offset.Zero)
}) {
    drawImage(patch.image, filterQuality = patch.filter(sourceToScreen, previewPixel))
}

/** The source pixels a canvas of [size] shows. */
internal fun visibleSource(
    size: Size,
    sourceToScreen: Matrix,
): PixelRect {
    val shown = Matrix(sourceToScreen.values.copyOf()).apply { invert() }.map(Rect(Offset.Zero, size))
    val left = floor(shown.left).toInt()
    val top = floor(shown.top).toInt()
    return PixelRect(left, top, ceil(shown.right).toInt() - left, ceil(shown.bottom).toInt() - top)
}

private const val COMMITTED_TIMEOUT_MS = 5_000L

// Between 1 and the 2 of a render at half size, since the sizes are rounded to whole pixels
private const val COARSER = 1.5f
