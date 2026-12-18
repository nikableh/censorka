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
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Segment
import moe.nikableh.censorka.domain.geometry.SnapFrame
import moe.nikableh.censorka.domain.geometry.regionHandles
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.SelectionCombine
import moe.nikableh.censorka.ui.editor.SelectionState

/**
 * The live selection of frames 8 and 9 and the selected layer of frame 10, drawn over the canvas. A layer being
 * dragged draws in [layerPaint] over [images]'s render without it, and stays drawn after lift until the preview
 * shows the change.
 */
@Composable
fun EditOverlay(
    document: Document,
    selection: SelectionState,
    editState: CanvasEditState,
    images: EditorImages?,
    layerPaint: LivePaint?,
    sourceToScreen: Matrix,
    outputToScreen: Matrix,
    outputSize: ImageSize,
    screenScale: Float,
    density: Float,
    showHandles: Boolean,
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
    LaunchedEffect(selection.parts, editState.settlingFrom) {
        val from = editState.settlingFrom ?: return@LaunchedEffect
        if (selection.parts != from) {
            editState.settle()
            return@LaunchedEffect
        }
        // A refused edit leaves the parts as they were, so the drawn edit gives way after a while
        delay(COMMITTED_TIMEOUT_MS)
        editState.settle()
    }
    val stand = CensorkaTheme.colors.overlay.inkSoft
    Canvas(modifier.fillMaxSize()) {
        val selectedLayer = selection.layer?.layer
        val live = editState.layer ?: editState.committedLayer?.takeIf { it.over === redacted }?.layer
        val without = images?.withoutLayer?.takeIf { images.withoutLayerId == live?.id }
        val layer = selectedLayer?.takeIf { it.id == live?.id } ?: live?.let { document.layer(it.id) }
        if (live != null && without != null && layer != null) {
            drawOutputImage(without, outputSize, outputToScreen, if (screenScale < 1f) FilterQuality.Medium else FilterQuality.Low)
            if (!layer.hidden) {
                val paint =
                    layerPaint?.resolve(live.shape.samplePoints(), document.imageSize, document.transform) ?: StrokePaint.Pending(stand)
                drawLiveLayer(live.shape, paint, layer.previewOpacity, sourceToScreen, outputSize, outputToScreen)
            }
        }

        val parts = shownParts(selection, editState)
        if (parts.isNotEmpty()) {
            drawSelectionOutline(regionPath(parts), sourceToScreen)
            if (showHandles && editState.newPart == null && editState.polygon.isEmpty()) {
                val handles = regionHandles(parts, SnapFrame.of(parts, document.imageSize, document.transform))
                drawSelectionHandles(
                    corners = handles.filter { it.edges.size == 2 }.map { sourceToScreen.map(it.position) },
                    sides = handles.filter { it.edges.size == 1 }.map { sourceToScreen.map(it.position) },
                )
            }
        }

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

/** The selection as the user last left it: a drag in progress, then the part being drawn joined as the ViewModel will. */
private fun shownParts(
    selection: SelectionState,
    editState: CanvasEditState,
): List<RegionPart> {
    val base = editState.selection ?: selection.parts.takeIf { editState.settlingFrom == null } ?: editState.settlingFrom.orEmpty()
    val part = editState.newPart ?: return base
    return if (selection.combine == SelectionCombine.New || base.isEmpty()) {
        listOf(part.copy(op = CombineOp.Add))
    } else {
        base + part
    }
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
