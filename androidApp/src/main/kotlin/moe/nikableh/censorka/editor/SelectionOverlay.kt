package moe.nikableh.censorka.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Segment
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.geometry.contains
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.SelectionState

/**
 * The area Select draws, frame 8, and the selected layer of frame 10, drawn over the canvas. The area fills with
 * [areaPaint] as a stroke in progress does. A layer being dragged draws over [images]'s render without it. Both stay
 * drawn after lift until the preview shows the change.
 */
@Composable
fun EditOverlay(
    document: Document,
    selection: SelectionState,
    editState: CanvasEditState,
    images: EditorImages?,
    areaPaint: LivePaint,
    sourceToScreen: Matrix,
    outputToScreen: Matrix,
    outputSize: ImageSize,
    screenScale: Float,
    density: Float,
    modifier: Modifier = Modifier,
) {
    val redacted = images?.redacted
    LaunchedEffect(redacted, editState.committedLayer) {
        val committed = editState.committedLayer ?: return@LaunchedEffect
        if (committed.over !== redacted) {
            editState.committedLayer = null
            return@LaunchedEffect
        }
        delay(COMMITTED_TIMEOUT_MS)
        editState.committedLayer = null
    }
    LaunchedEffect(redacted, editState.committedArea) {
        val committed = editState.committedArea ?: return@LaunchedEffect
        if (committed.over !== redacted) {
            editState.committedArea = null
            return@LaunchedEffect
        }
        // A refused area leaves no new preview, so it gives way after a while
        delay(COMMITTED_TIMEOUT_MS)
        editState.committedArea = null
    }
    val stand = CensorkaTheme.colors.overlay.inkSoft
    Canvas(modifier.fillMaxSize()) {
        val selectedLayer = selection.layer?.layer
        val live = editState.layer ?: editState.committedLayer?.takeIf { it.over === redacted }?.layer
        val without = images?.withoutLayer?.takeIf { images.withoutLayerId == live?.id }
        val layer = selectedLayer?.takeIf { it.id == live?.id } ?: live?.let { document.layer(it.id) }
        if (live != null && without != null && layer != null) {
            drawOutputImage(without, outputSize, outputToScreen, if (screenScale < 1f) FilterQuality.Medium else FilterQuality.Low)
            drawLiveLayer(layer, live.shape, sourceToScreen, outputSize, outputToScreen, stand)
        }

        editState.committedArea?.takeIf { it.over === redacted }?.let { committed ->
            drawLiveArea(committed.area, areaPaint.resolveArea(committed.area, document), sourceToScreen, outputSize, outputToScreen)
        }
        editState.shownArea?.let { area ->
            drawLiveArea(area, areaPaint.resolveArea(area, document), sourceToScreen, outputSize, outputToScreen)
        }
        // A polygon in progress has its own dashed corners
        editState.area?.let { drawAreaOutline(it.path(), sourceToScreen) }

        val scale = screenScale / density
        document.layers.forEach { reviewed ->
            if (!reviewed.inReview || reviewed.hidden || reviewed.id == selectedLayer?.id) return@forEach
            val shape = live?.takeIf { it.id == reviewed.id }?.shape ?: reviewed.shape
            editOutline(shape, document, Spacing.s4.value / scale, Strokes.regular.value / scale)?.let { outline ->
                drawReviewOutline(outline.corners.map(sourceToScreen::map), outline.keyline.map(sourceToScreen::map))
            }
        }

        if (selectedLayer != null) {
            val shape = live?.takeIf { it.id == selectedLayer.id }?.shape ?: selectedLayer.shape
            editOutline(shape, document, ComponentSizes.editOutlineLayerGap.value / scale, Strokes.regular.value / scale)?.let { outline ->
                val editable = selection.layer?.edit == Availability.Available
                drawLayerOutline(
                    corners = outline.corners.map(sourceToScreen::map),
                    keyline = outline.keyline.map(sourceToScreen::map),
                    handles = if (editable) outline.handles.map { sourceToScreen.map(it.knob) } else emptyList(),
                )
            }
        }

        drawPolygonDraft(editState.polygon.map(sourceToScreen::map), editState.polygonFinger?.let(sourceToScreen::map))
        editState.guides.forEach { drawSnapGuide(sourceToScreen.map(it.start), sourceToScreen.map(it.end)) }
        editState.touch?.let { drawTouchMarker(it) }
    }
}

/** The paint of an area in progress. Smart fill takes the median of the preview inside it. */
private fun LivePaint.resolveArea(
    area: RegionPrimitive,
    document: Document,
): StrokePaint = resolve(area.samples(), document.imageSize, document.transform)

/** Points spread on a grid over [area]'s box, the ones inside it, so a median sees the whole area. */
private fun RegionPrimitive.samples(): List<Point> {
    val box = bounds() ?: return emptyList()
    return (0 until AREA_GRID)
        .flatMap { i ->
            (0 until AREA_GRID).map { j ->
                Point(box.left + box.width * (i + 0.5f) / AREA_GRID, box.top + box.height * (j + 0.5f) / AREA_GRID)
            }
        }.filter { contains(it) }
}

/** Frame 18's haptic tick when a selection or layer edit lands on a snapped line it was not on. */
@Composable
fun GuideTicks(
    enabled: Boolean,
    guides: List<Segment>,
) {
    val haptics = LocalHapticFeedback.current
    val currentEnabled by rememberUpdatedState(enabled)
    var lastKeys by remember { mutableStateOf(emptySet<Pair<Int, Int>>()) }
    // Keyed on the line, so sliding along a snapped edge, which moves the guide's ends, does not tick each frame
    val keys = guides.map { it.lineKey() }.toSet()
    LaunchedEffect(keys) {
        if (keys.any { it !in lastKeys } && currentEnabled) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        lastKeys = keys
    }
}

private const val COMMITTED_TIMEOUT_MS = 5000L

// 64 points, as many as a stroke's median takes
private const val AREA_GRID = 8
