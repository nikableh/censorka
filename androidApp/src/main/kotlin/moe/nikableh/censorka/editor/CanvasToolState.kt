package moe.nikableh.censorka.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.unit.IntOffset
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels

/**
 * What one finger is doing on the canvas right now: a brush stroke in progress or the eyedropper's aim. Compose state
 * only, so a stroke is drawn at frame rate and reaches the ViewModel once, when the finger lifts.
 */
@Stable
class CanvasToolState {
    /** The stroke under the finger in source pixels. Empty when no stroke is in progress. */
    val livePoints = mutableStateListOf<Point>()

    /** Where the finger that drives the stroke or the eyedropper is, in canvas pixels. Shows the loupe. */
    var touch by mutableStateOf<Offset?>(null)
        private set

    /**
     * A stroke that ended and was handed to the ViewModel. It stays drawn while [CommittedStroke.over] is still on
     * screen, so the stroke does not blink out until the preview with it arrives.
     */
    var committed by mutableStateOf<CommittedStroke?>(null)

    /** The source pixel under the eyedropper. */
    var aimPixel by mutableStateOf<IntOffset?>(null)
        private set

    /** The full resolution pixels around [aimPixel], or an older pixel while the next read runs. */
    var patch by mutableStateOf<ColourPatch?>(null)

    /** The finger lifted on this pixel. The colour is picked once [patch] covers it. */
    var pendingPick by mutableStateOf<IntOffset?>(null)

    val drawing: Boolean get() = livePoints.isNotEmpty()

    fun startStroke(
        at: Offset,
        point: Point,
    ) {
        livePoints.clear()
        livePoints += point
        touch = at
    }

    fun extendStroke(
        at: Offset,
        point: Point,
    ) {
        livePoints += point
        touch = at
    }

    /** The finished points, which leave the live stroke empty. */
    fun endStroke(): List<Point> {
        val points = livePoints.toList()
        cancelStroke()
        return points
    }

    fun cancelStroke() {
        livePoints.clear()
        touch = null
    }

    /** A new aim drops any lift still waiting for its read, so only the latest lift can pick. */
    fun aim(
        at: Offset,
        pixel: IntOffset,
    ) {
        pendingPick = null
        touch = at
        aimPixel = pixel
    }

    fun cancelAim() {
        touch = null
        aimPixel = null
        pendingPick = null
    }

    fun endAim(): IntOffset? {
        val pixel = aimPixel
        touch = null
        return pixel
    }

    /** Clears everything the eyedropper holds, for when picking ends. */
    fun resetPicking() {
        cancelAim()
        patch = null
    }

    /** Puts a stroke and a finger on screen without a gesture, for previews and screenshot tests. */
    fun show(
        points: List<Point>,
        at: Offset?,
    ) {
        livePoints.clear()
        livePoints += points
        touch = at
    }

    /** Puts the eyedropper's aim on screen without a gesture, for previews and screenshot tests. */
    fun showAim(
        at: Offset,
        pixel: IntOffset,
        patch: ColourPatch?,
    ) {
        aim(at, pixel)
        this.patch = patch
    }
}

/** A stroke handed to the ViewModel, drawn until the preview images stop being [over]. */
class CommittedStroke(
    val points: List<Point>,
    val look: StrokeLook,
    val over: ImageBitmap?,
)

/** Pixels the eyedropper read around [centre], as a bitmap for the loupe. */
class ColourPatch(
    val centre: IntOffset,
    val rect: PixelRect,
    val pixels: Pixels,
    val bitmap: ImageBitmap,
) {
    /** 0xRRGGBB at [pixel], or null outside the patch. */
    fun rgbAt(pixel: IntOffset): Int? {
        val x = pixel.x - rect.left
        val y = pixel.y - rect.top
        if (x !in 0 until pixels.width || y !in 0 until pixels.height) return null
        return pixels.argb[y * pixels.width + x] and RGB
    }

    companion object {
        /** 24 source pixels across cover the 128 dp loupe at 8 dp a pixel, turned to any angle. */
        const val SIDE = 24

        fun rectAround(pixel: IntOffset): PixelRect = PixelRect(pixel.x - SIDE / 2, pixel.y - SIDE / 2, SIDE, SIDE)
    }
}

/**
 * Maps source pixels to canvas pixels: the image transform, then the fit and the two-finger view. Built from three
 * mapped points, so it follows [sourceToOutput] and [CanvasViewState.outputToScreen] exactly.
 */
fun sourceToScreenMatrix(
    viewState: CanvasViewState,
    fit: CanvasFit,
    imageSize: ImageSize,
    transform: ImageTransform,
): Matrix {
    fun map(
        x: Float,
        y: Float,
    ): Offset {
        val output = sourceToOutput(Point(x, y), imageSize, transform)
        return viewState.outputToScreen(Offset(output.x, output.y), fit)
    }
    val origin = map(0f, 0f)
    val unitX = map(1f, 0f) - origin
    val unitY = map(0f, 1f) - origin
    return Matrix().apply {
        values[Matrix.ScaleX] = unitX.x
        values[Matrix.SkewY] = unitX.y
        values[Matrix.SkewX] = unitY.x
        values[Matrix.ScaleY] = unitY.y
        values[Matrix.TranslateX] = origin.x
        values[Matrix.TranslateY] = origin.y
    }
}

private const val RGB = 0xFFFFFF
