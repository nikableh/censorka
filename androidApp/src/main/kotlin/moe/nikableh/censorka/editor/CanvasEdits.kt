package moe.nikableh.censorka.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.BoxEdge
import moe.nikableh.censorka.domain.geometry.HIT_SLOP_DP
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.SNAP_DISTANCE_DP
import moe.nikableh.censorka.domain.geometry.Segment
import moe.nikableh.censorka.domain.geometry.SnapFrame
import moe.nikableh.censorka.domain.geometry.SnapTargets
import moe.nikableh.censorka.domain.geometry.barFrame
import moe.nikableh.censorka.domain.geometry.dragBarSide
import moe.nikableh.censorka.domain.geometry.dragStrokeEnd
import moe.nikableh.censorka.domain.geometry.drawnPrimitive
import moe.nikableh.censorka.domain.geometry.hasArea
import moe.nikableh.censorka.domain.geometry.hitTest
import moe.nikableh.censorka.domain.geometry.isHit
import moe.nikableh.censorka.domain.geometry.moveRegion
import moe.nikableh.censorka.domain.geometry.moveStroke
import moe.nikableh.censorka.domain.geometry.regionBox
import moe.nikableh.censorka.domain.geometry.regionHandles
import moe.nikableh.censorka.domain.geometry.resizeRegion
import moe.nikableh.censorka.domain.geometry.snapCorner
import moe.nikableh.censorka.domain.geometry.snapTargetsIn
import moe.nikableh.censorka.domain.geometry.strokeBox
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.SelectionCombine
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A one finger drag the canvas handed to a selection or layer edit. Points are in source pixels. */
interface CanvasDrag {
    fun moveTo(source: Point)

    fun end()

    fun cancel()

    /** The finger lifted without moving. True when the drag uses that, as a polygon corner does. */
    fun tap(): Boolean = false

    /**
     * Whether a finger held still gives way to a long press. A drag that grabbed an existing shape or handle keeps the
     * finger, since a pause to aim before moving is no request to select.
     */
    val yieldsToLongPress: Boolean get() = true
}

/** A layer's shape while a drag changes it. */
data class LiveLayer(
    val id: LayerId,
    val shape: LayerShape,
)

/** A layer change handed to the ViewModel, drawn until the preview stops being [over]. */
class CommittedLayer(
    val layer: LiveLayer,
    val over: ImageBitmap?,
)

/**
 * Selection and layer edits in progress: Compose state only, so a drag is drawn at frame rate and reaches the
 * ViewModel once, on lift. Polygon corners stay here between taps until the polygon closes.
 */
@Stable
class CanvasEditState {
    /** The live selection while a move or handle drag runs on it. */
    var selection by mutableStateOf<List<RegionPart>?>(null)

    /** A new selection part being dragged out. */
    var newPart by mutableStateOf<RegionPart?>(null)

    var layer by mutableStateOf<LiveLayer?>(null)
    var committedLayer by mutableStateOf<CommittedLayer?>(null)

    /** The live selection the ViewModel had when a selection edit was handed over. The edit stays drawn until it changes. */
    var settlingFrom by mutableStateOf<List<RegionPart>?>(null)

    var guides by mutableStateOf(emptyList<Segment>())
    val polygon = mutableStateListOf<Point>()
    var polygonFinger by mutableStateOf<Point?>(null)

    /** The finger driving an edit, in canvas pixels. Shows the loupe or the touch ring. */
    var touch by mutableStateOf<Offset?>(null)

    /** A drag on the selected layer was refused because it is locked, until the options row shows the reason. */
    var lockedDrag by mutableStateOf(false)

    val editing: Boolean get() = touch != null

    fun clearDrag() {
        selection = null
        newPart = null
        layer = null
        guides = emptyList()
        polygonFinger = null
        touch = null
    }

    fun settle() {
        settlingFrom = null
        selection = null
        newPart = null
    }
}

/** A handle of the selected layer or the live selection, with what dragging it does. [knob] is where it is drawn and caught. */
sealed interface EditHandle {
    val knob: Point

    /** A corner or side of a region's box. */
    data class Edges(
        val edges: Set<BoxEdge>,
        override val knob: Point,
    ) : EditHandle

    /** Frame 10's end handles on the outline past a bar's ends, which change its length along it. [end] is the end point. */
    data class End(
        val atStart: Boolean,
        val end: Point,
        override val knob: Point,
    ) : EditHandle

    /**
     * Frame 10's handle on one side of a bar, the [right] one looking from its start to its end or the left one. It
     * moves that side alone. [edge] is the point on that side it stands for.
     */
    data class Side(
        val right: Boolean,
        val edge: Point,
        override val knob: Point,
    ) : EditHandle
}

/**
 * Frame 10's outline around a layer, in source pixels: the white line at [corners] and the ink ring outside it at
 * [keyline], with the handles.
 */
data class EditOutline(
    val corners: List<Point>,
    val keyline: List<Point>,
    val handles: List<EditHandle>,
)

/**
 * The outline and handles of [shape]. [gap] is frame 10's distance from the layer to its white line and [ring] the
 * further distance to its ink ring, both in source pixels. Regions get the handles [regionHandles] gives. A bar, a
 * stroke the ruler drew, gets a handle on each of its four sides, and a freehand stroke only an outline, since moving
 * one end would kink it.
 */
fun editOutline(
    shape: LayerShape,
    document: Document,
    gap: Float,
    ring: Float = 0f,
): EditOutline? =
    when (shape) {
        is LayerShape.Region -> {
            val frame = SnapFrame.of(shape.parts, document.imageSize, document.transform)
            regionBox(shape.parts, frame)?.let { box ->
                EditOutline(
                    box.inflate(gap).corners(frame),
                    box.inflate(gap + ring).corners(frame),
                    regionHandles(shape.parts, frame).map { EditHandle.Edges(it.edges, it.position) },
                )
            }
        }

        is LayerShape.Stroke -> {
            strokeOutline(shape, document, gap, ring)
        }
    }

private fun strokeOutline(
    stroke: LayerShape.Stroke,
    document: Document,
    gap: Float,
    ring: Float,
): EditOutline? {
    if (stroke.points.isEmpty()) return null
    val half = stroke.width / 2f
    val bar = barFrame(stroke)
    if (bar == null) {
        val frame = SnapFrame.shown(document.imageSize, document.transform)
        val box = stroke.strokeBox(stroke.points.map(frame::toFrame)) ?: return null
        return EditOutline(box.inflate(gap).corners(frame), box.inflate(gap + ring).corners(frame), emptyList())
    }
    // The bar's frame runs from its first point to its last, so the first point has the smaller x
    val along = stroke.points.map(bar::toFrame)
    val line = along.first().y
    val cap = if (stroke.caps == EndCaps.Round) half else 0f
    val start = along.first().x - cap
    val end = along.last().x + cap
    val box = Rect(start, line - half, end, line + half)
    val middle = (start + end) / 2f
    return EditOutline(
        box.inflate(gap).corners(bar),
        box.inflate(gap + ring).corners(bar),
        listOf(
            EditHandle.End(atStart = true, end = stroke.points.first(), knob = bar.fromFrame(Point(start - gap, line))),
            EditHandle.End(atStart = false, end = stroke.points.last(), knob = bar.fromFrame(Point(end + gap, line))),
            EditHandle.Side(
                right = true,
                edge = bar.fromFrame(Point(middle, line + half)),
                knob =
                    bar.fromFrame(
                        Point(
                            middle,
                            line + half + gap,
                        ),
                    ),
            ),
            EditHandle.Side(
                right = false,
                edge = bar.fromFrame(Point(middle, line - half)),
                knob =
                    bar.fromFrame(
                        Point(
                            middle,
                            line - half - gap,
                        ),
                    ),
            ),
        ),
    )
}

private fun Rect.corners(frame: SnapFrame): List<Point> =
    listOf(Point(left, top), Point(right, top), Point(right, bottom), Point(left, bottom)).map(frame::fromFrame)

/**
 * What one finger does with the Select tool and on a selected layer, rebuilt on each recomposition with the current
 * state. [viewScale] is dp per source pixel and [sourceToScreen] maps source to canvas pixels.
 */
class CanvasEdits(
    private val state: EditorUiState.Ready,
    private val editState: CanvasEditState,
    private val viewScale: Float,
    private val density: Float,
    private val sourceToScreen: Matrix,
    private val actions: EditorActions,
    private val image: ImageBitmap?,
) {
    private val document = state.document
    private val tolerance = if (viewScale > 0f) SNAP_DISTANCE_DP / viewScale else 0f
    private val slop = if (viewScale > 0f) HIT_SLOP_DP / viewScale else 0f

    // Half the touch target, so a handle catches a finger anywhere on its hit area
    private val reach = Sizes.touchTarget.value / 2 * density
    private val knobReach = ComponentSizes.editHandleCorner.value / 2 * density

    /** The finger landed. Null leaves it to the tool, so the brush draws. */
    fun grab(
        screen: Offset,
        source: Point,
    ): CanvasDrag? {
        if (state.tool == EditorTool.Select && editState.polygon.isNotEmpty()) return PolygonDrag(source)
        layerDrag(screen, source)?.let { return it }
        if (state.tool != EditorTool.Select) return null
        selectionDrag(screen, source)?.let { return it }
        return when (state.selection.shape) {
            SelectionShape.Rectangle, SelectionShape.Ellipse -> ShapeDrag(source)
            SelectionShape.Lasso -> LassoDrag(source)
            SelectionShape.Polygon -> PolygonDrag(source)
        }
    }

    /** A lift without movement that no drag took. With Select it picks the layer under the finger or clears. */
    fun tap(source: Point) {
        if (state.tool == EditorTool.Select &&
            state.selection.shape != SelectionShape.Polygon
        ) {
            actions.selection.onImageTap(source, viewScale)
        }
    }

    /** A long press with any tool selects the layer under the finger. False when nothing is there, so a stroke goes on. */
    fun longPress(source: Point): Boolean {
        if (hitTest(document, source, slop) == null) return false
        actions.selection.onImageLongPress(source, viewScale)
        return true
    }

    private fun layerDrag(
        screen: Offset,
        source: Point,
    ): CanvasDrag? {
        val selected = state.selection.layer ?: return null
        val layer = document.layer(selected.id) ?: return null
        val shape = layer.shape
        if (selected.edit != Availability.Available) return if (shape.isHit(source, slop)) LockedDrag() else null
        val outline = editOutline(shape, document, ComponentSizes.editOutlineLayerGap.value / viewScale)
        val handle = outline?.handles?.nearestTo(screen, inside = shape.isHit(source, 0f))
        if (handle != null) {
            return when (handle) {
                is EditHandle.Edges -> {
                    val region = shape as LayerShape.Region
                    val frame = SnapFrame.of(region.parts, document.imageSize, document.transform)
                    val targets = targetsIn(frame, layer.id)
                    val offset = handle.knob - source
                    LayerDrag(layer.id, shape) { finger ->
                        resizeRegion(region.parts, frame, handle.edges, finger + offset, targets, tolerance).let {
                            LayerShape.Region(it.parts) to it.guides
                        }
                    }
                }

                is EditHandle.End -> {
                    val stroke = shape as LayerShape.Stroke
                    val targets = barFrame(stroke)?.let { targetsIn(it, layer.id) }
                    val offset = handle.end - source
                    LayerDrag(layer.id, shape) { finger ->
                        dragStrokeEnd(stroke, handle.atStart, finger + offset, targets, tolerance).let { it.stroke to it.guides }
                    }
                }

                is EditHandle.Side -> {
                    val stroke = shape as LayerShape.Stroke
                    val offset = handle.edge - source
                    LayerDrag(layer.id, shape) { finger -> dragBarSide(stroke, handle.right, finger + offset) to emptyList() }
                }
            }
        }
        if (!shape.isHit(source, slop)) return null
        return when (shape) {
            is LayerShape.Region -> {
                val frame = SnapFrame.of(shape.parts, document.imageSize, document.transform)
                val targets = targetsIn(frame, layer.id)
                LayerDrag(layer.id, shape) { finger ->
                    moveRegion(shape.parts, finger - source, frame, targets, tolerance).let { LayerShape.Region(it.parts) to it.guides }
                }
            }

            is LayerShape.Stroke -> {
                val targets = barFrame(shape)?.let { targetsIn(it, layer.id) }
                LayerDrag(
                    layer.id,
                    shape,
                ) { finger -> moveStroke(shape, finger - source, targets, tolerance).let { it.stroke to it.guides } }
            }
        }
    }

    private fun selectionDrag(
        screen: Offset,
        source: Point,
    ): CanvasDrag? {
        val parts = state.selection.parts
        if (parts.isEmpty()) return null
        val frame = SnapFrame.of(parts, document.imageSize, document.transform)
        val handle =
            regionHandles(parts, frame)
                .map { EditHandle.Edges(it.edges, it.position) }
                .nearestTo(screen, inside = LayerShape.Region(parts).isHit(source, 0f)) as? EditHandle.Edges
        val targets = targetsIn(frame, exclude = null)
        if (handle != null) {
            val offset = handle.knob - source
            return SelectionDrag(parts) { finger ->
                resizeRegion(parts, frame, handle.edges, finger + offset, targets, tolerance).let { it.parts to it.guides }
            }
        }
        // With Add or Subtract chosen, a drag inside draws the next part instead of moving the selection
        if (state.selection.combine != SelectionCombine.New || !LayerShape.Region(parts).isHit(source, 0f)) return null
        return SelectionDrag(
            parts,
        ) { finger -> moveRegion(parts, finger - source, frame, targets, tolerance).let { it.parts to it.guides } }
    }

    private fun targetsIn(
        frame: SnapFrame,
        exclude: LayerId?,
        extra: List<LayerShape> = emptyList(),
    ): SnapTargets? = if (state.snapToLayers) snapTargetsIn(document, frame, exclude, extra) else null

    /** The live selection as a snap target for a new Add or Subtract part. */
    private fun joining(): List<LayerShape> =
        if (state.selection.combine != SelectionCombine.New && state.selection.parts.isNotEmpty()) {
            listOf(LayerShape.Region(state.selection.parts))
        } else {
            emptyList()
        }

    private fun newOp(): CombineOp = if (state.selection.combine == SelectionCombine.Subtract) CombineOp.Subtract else CombineOp.Add

    /**
     * The handle a finger at [screen] takes. On the shape itself only a finger on a knob takes one, since a thin bar's
     * side handle sits within a finger's reach of all of it and the body has to stay movable.
     */
    private fun List<EditHandle>.nearestTo(
        screen: Offset,
        inside: Boolean,
    ): EditHandle? =
        map { it to (sourceToScreen.map(it.knob) - screen).getDistance() }
            .filter { it.second <= if (inside) knobReach else reach }
            .minByOrNull { it.second }
            ?.first

    /** Moves or resizes a layer from its shape at the gesture's start, so a snapped edge never sticks. */
    private inner class LayerDrag(
        private val id: LayerId,
        private val start: LayerShape,
        private val shapeAt: (Point) -> Pair<LayerShape, List<Segment>>,
    ) : CanvasDrag {
        override val yieldsToLongPress: Boolean get() = false

        override fun moveTo(source: Point) {
            val (shape, guides) = shapeAt(source)
            editState.layer = LiveLayer(id, shape)
            editState.guides = guides
        }

        override fun end() {
            val shape = editState.layer?.shape
            editState.clearDrag()
            if (shape == null || shape == start) return
            editState.committedLayer = CommittedLayer(LiveLayer(id, shape), image)
            actions.selection.onLayerChange(id, shape)
        }

        override fun cancel() = editState.clearDrag()
    }

    /**
     * Takes a drag on a locked layer, which would move it if it were unlocked, so it neither draws nor refuses silently.
     * It yields to a long press, since there is no drag a pause to aim could lose.
     */
    private inner class LockedDrag : CanvasDrag {
        override fun moveTo(source: Point) = Unit

        override fun end() {
            editState.clearDrag()
            editState.lockedDrag = true
        }

        override fun cancel() = editState.clearDrag()
    }

    private inner class SelectionDrag(
        private val start: List<RegionPart>,
        private val partsAt: (Point) -> Pair<List<RegionPart>, List<Segment>>,
    ) : CanvasDrag {
        override val yieldsToLongPress: Boolean get() = false

        override fun moveTo(source: Point) {
            val (parts, guides) = partsAt(source)
            editState.selection = parts
            editState.guides = guides
        }

        override fun end() {
            val parts = editState.selection
            editState.guides = emptyList()
            editState.touch = null
            if (parts == null || parts == start) {
                editState.settle()
                return
            }
            editState.settlingFrom = start
            actions.selection.onSelectionChange(parts)
        }

        override fun cancel() {
            editState.clearDrag()
        }
    }

    /** A rectangle or ellipse dragged out upright on the image as shown, or along the ruler while it is on. */
    private inner class ShapeDrag(
        private val anchor: Point,
    ) : CanvasDrag {
        private val frame =
            if (state.ruler.isOn) {
                SnapFrame.ruler(state.ruler.angleDegrees, document.imageSize, document.transform)
            } else {
                SnapFrame.shown(document.imageSize, document.transform)
            }
        private val targets = targetsIn(frame, exclude = null, extra = joining())

        override fun moveTo(source: Point) {
            val snap = drawnPrimitive(state.selection.shape, anchor, source, frame, targets, tolerance, state.selection.drawsSquare)
            editState.newPart = RegionPart(newOp(), snap.primitive)
            editState.guides = snap.guides
        }

        override fun end() = finish(editState.newPart?.primitive)

        override fun cancel() = editState.clearDrag()
    }

    private inner class LassoDrag(
        start: Point,
    ) : CanvasDrag {
        private val points = mutableListOf(start)

        override fun moveTo(source: Point) {
            if ((sourceToScreen.map(source) - sourceToScreen.map(points.last())).getDistance() < LASSO_STEP_DP * density) return
            points += source
            editState.newPart = RegionPart(newOp(), RegionPrimitive.Lasso(points.toList()))
        }

        override fun end() = finish(RegionPrimitive.Lasso(points.toList()))

        override fun cancel() = editState.clearDrag()
    }

    private fun finish(primitive: RegionPrimitive?) {
        editState.guides = emptyList()
        editState.touch = null
        if (primitive == null || !primitive.hasArea()) {
            editState.settle()
            return
        }
        editState.newPart = RegionPart(newOp(), primitive)
        editState.settlingFrom = state.selection.parts
        actions.selection.onSelectionDraw(primitive)
    }

    /**
     * Frame 8's polygon: each lift places a corner where the finger is, snapped on each axis, and a corner placed on
     * the first one closes the polygon once it has three.
     */
    private inner class PolygonDrag(
        start: Point,
    ) : CanvasDrag {
        private val frame =
            if (state.selection.combine != SelectionCombine.New && state.selection.parts.isNotEmpty()) {
                SnapFrame.of(state.selection.parts, document.imageSize, document.transform)
            } else {
                SnapFrame.shown(document.imageSize, document.transform)
            }
        private val targets = targetsIn(frame, exclude = null, extra = joining())

        init {
            moveTo(start)
        }

        override fun moveTo(source: Point) {
            val snap = snapCorner(source, frame, targets, tolerance)
            editState.polygonFinger = snap.point
            editState.guides = snap.guides
        }

        override fun end() {
            val corner = editState.polygonFinger
            editState.polygonFinger = null
            editState.guides = emptyList()
            editState.touch = null
            if (corner == null) return
            val corners = editState.polygon
            val first = corners.firstOrNull()
            if (first != null && corners.size >= MIN_CORNERS &&
                (sourceToScreen.map(first) - sourceToScreen.map(corner)).getDistance() <= reach
            ) {
                val polygon = RegionPrimitive.Polygon(corners.toList())
                corners.clear()
                finish(polygon)
            } else if (first == null || corners.last() != corner) {
                corners += corner
            }
        }

        override fun tap(): Boolean {
            end()
            return true
        }

        override fun cancel() {
            editState.polygonFinger = null
            editState.guides = emptyList()
            editState.touch = null
        }
    }

    private companion object {
        /** Lasso points closer than this on screen add nothing. */
        const val LASSO_STEP_DP = 2f
        const val MIN_CORNERS = 3
    }
}

/** The snapped line a guide lies on, so a box sliding along one edge keeps the same key and ticks only once. */
fun Segment.lineKey(): Pair<Int, Int> {
    var dx = end.x - start.x
    var dy = end.y - start.y
    val length = hypot(dx, dy)
    if (length == 0f) return (start.x * 2).roundToInt() to (start.y * 2).roundToInt()
    // One direction per line, so a guide drawn either way round gives the same key
    if (dy < 0f || (dy == 0f && dx < 0f)) {
        dx = -dx
        dy = -dy
    }
    val degrees = atan2(dy, dx) * 180f / PI.toFloat()
    val offset = (dx * start.y - dy * start.x) / length
    return degrees.roundToInt() % 180 to (offset * 2).roundToInt()
}
