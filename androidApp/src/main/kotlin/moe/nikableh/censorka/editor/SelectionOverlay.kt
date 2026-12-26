package moe.nikableh.censorka.editor

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.geometry.Segment
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.SelectionState

/**
 * The edge of the area Select draws, frame 8, and the outline of the selected layer, frame 10, drawn over the canvas.
 * Each layer of a group has an outline without handles, and so has the text being [typed].
 * While a layer changes its frame fades out, but for the rotate knob a finger holds.
 * [document] is the one the canvas shows, so the outline follows a drag of its layer and stays with it after lift.
 */
@Composable
fun EditOverlay(
    document: Document,
    selection: SelectionState,
    editState: CanvasEditState,
    sourceToScreen: Matrix,
    screenScale: Float,
    density: Float,
    modifier: Modifier = Modifier,
    typed: LayerShape.Text? = null,
) {
    val hidden = editState.hidesFrame || steppedLately(editState, selection.layer?.id)
    val frameAlpha by frameAlpha(hidden)
    val knobAlpha by frameAlpha(hidden && !editState.knobHeld)
    Canvas(modifier.fillMaxSize()) {
        val selectedLayer = selection.layer?.layer
        // A polygon in progress has its own dashed corners
        editState.area?.let { drawAreaOutline(it.path(), sourceToScreen) }

        val scale = screenScale / density
        if (selectedLayer != null) {
            // A turn draws the outline without it, turned, so the knob stays under the finger
            val turn = editState.turn
            val shape = turn?.shape ?: document.layer(selectedLayer.id)?.shape ?: selectedLayer.shape
            val cornerEdit = selection.layer?.corners == true
            val middleSide = if (cornerEdit) shortestMiddleSide(scale) else null
            val gap = ComponentSizes.editOutlineLayerGap.value / scale
            val linked = selection.layer?.linked != false
            editOutline(shape, document, gap, Strokes.regular.value / scale, middleSide, rotateStem(scale), linked)?.let { start ->
                val turned = if (turn != null) start.turned(turn.pivot, turn.degrees) else start
                val outline = turned.unlocked(selection.layer?.locks.orEmpty())
                if (cornerEdit) {
                    drawCornerOutline(
                        corners = outline.corners.map(sourceToScreen::map),
                        middles = outline.handles.filterIsInstance<EditHandle.Middle>().map { sourceToScreen.map(it.knob) },
                        // A drag can add a corner, which shifts the marked index until the drag is recorded
                        marked = selection.layer?.markedCorner?.takeIf { shape == selectedLayer.shape },
                    )
                } else {
                    val editable = selection.layer?.edit == Availability.Available
                    val (rotate, resize) = outline.handles.partition { it is EditHandle.Rotate }
                    drawLayerOutline(
                        corners = outline.corners.map(sourceToScreen::map),
                        keyline = outline.keyline.map(sourceToScreen::map),
                        handles = if (editable) resize.map { sourceToScreen.map(it.knob) } else emptyList(),
                        rotate =
                            (rotate.firstOrNull() as? EditHandle.Rotate)?.takeIf { editable }?.let {
                                sourceToScreen.map(it.base) to sourceToScreen.map(it.knob)
                            },
                        alpha = frameAlpha,
                        rotateAlpha = knobAlpha,
                    )
                }
            }
        }

        fun drawPlainOutline(
            shape: LayerShape,
            alpha: Float,
        ) {
            val outline = editOutline(shape, document, ComponentSizes.editOutlineLayerGap.value / scale, Strokes.regular.value / scale)
            if (outline != null) {
                val corners = outline.corners.map(sourceToScreen::map)
                drawLayerOutline(corners, outline.keyline.map(sourceToScreen::map), handles = emptyList(), alpha = alpha)
            }
        }
        selection.group.mapNotNull { document.layer(it)?.shape }.forEach { drawPlainOutline(it, frameAlpha) }
        typed?.let { drawPlainOutline(it, alpha = 1f) }

        drawPolygonDraft(editState.polygon.map(sourceToScreen::map), editState.polygonFinger?.let(sourceToScreen::map))
        editState.guides.forEach { drawSnapGuide(sourceToScreen.map(it.start), sourceToScreen.map(it.end)) }
    }
}

@Composable
private fun frameAlpha(hidden: Boolean): State<Float> =
    animateFloatAsState(if (hidden) 0f else 1f, tween(FRAME_FADE_MILLIS, easing = LinearEasing), label = "frame")

/** Whether a key of the transform menu changed the layer [id] within [KEY_HOLD_MILLIS], so a run of taps does not flash its frame. */
@Composable
private fun steppedLately(
    editState: CanvasEditState,
    id: LayerId?,
): Boolean {
    var stepped by remember { mutableStateOf<LayerId?>(null) }
    val seen = remember { editState.keySteps }
    LaunchedEffect(editState.keySteps) {
        if (editState.keySteps == seen) return@LaunchedEffect
        stepped = id
        delay(KEY_HOLD_MILLIS)
        stepped = null
    }
    return id != null && stepped == id
}

/** How long a layer's frame takes to fade out and back in. */
internal const val FRAME_FADE_MILLIS = 150

/** How long the frame stays away after a key's last step. */
internal const val KEY_HOLD_MILLIS = 700L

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
