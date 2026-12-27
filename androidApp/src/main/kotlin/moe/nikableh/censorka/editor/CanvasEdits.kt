package moe.nikableh.censorka.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Matrix
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.area
import moe.nikableh.censorka.domain.document.draw
import moe.nikableh.censorka.domain.geometry.BoxEdge
import moe.nikableh.censorka.domain.geometry.HIT_SLOP_DP
import moe.nikableh.censorka.domain.geometry.LayerTransform
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.SNAP_DISTANCE_DP
import moe.nikableh.censorka.domain.geometry.Segment
import moe.nikableh.censorka.domain.geometry.SnapFrame
import moe.nikableh.censorka.domain.geometry.SnapTargets
import moe.nikableh.censorka.domain.geometry.TransformControl
import moe.nikableh.censorka.domain.geometry.boxHandles
import moe.nikableh.censorka.domain.geometry.drawnPrimitive
import moe.nikableh.censorka.domain.geometry.groupBox
import moe.nikableh.censorka.domain.geometry.halfTurnRange
import moe.nikableh.censorka.domain.geometry.hasArea
import moe.nikableh.censorka.domain.geometry.holdAnAxis
import moe.nikableh.censorka.domain.geometry.holdPlace
import moe.nikableh.censorka.domain.geometry.insertCorner
import moe.nikableh.censorka.domain.geometry.isHit
import moe.nikableh.censorka.domain.geometry.keepsRatio
import moe.nikableh.censorka.domain.geometry.moveCorner
import moe.nikableh.censorka.domain.geometry.moveGroup
import moe.nikableh.censorka.domain.geometry.moveRegion
import moe.nikableh.censorka.domain.geometry.ownFrame
import moe.nikableh.censorka.domain.geometry.pinched
import moe.nikableh.censorka.domain.geometry.polygonRegion
import moe.nikableh.censorka.domain.geometry.regionBox
import moe.nikableh.censorka.domain.geometry.resizeRegion
import moe.nikableh.censorka.domain.geometry.resized
import moe.nikableh.censorka.domain.geometry.rotationPivot
import moe.nikableh.censorka.domain.geometry.scaled
import moe.nikableh.censorka.domain.geometry.sideMiddles
import moe.nikableh.censorka.domain.geometry.singlePolygon
import moe.nikableh.censorka.domain.geometry.snapCorner
import moe.nikableh.censorka.domain.geometry.snapTargetsIn
import moe.nikableh.censorka.domain.geometry.strokeBox
import moe.nikableh.censorka.domain.geometry.transformed
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.domain.geometry.translationTo
import moe.nikableh.censorka.domain.geometry.unlocked
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A one finger drag the canvas handed to an area or a layer edit. Points are in source pixels. */
interface CanvasDrag {
    fun moveTo(source: Point)

    fun end()

    fun cancel()

    /** The finger lifted without moving. True when the drag uses that, as a polygon corner does. */
    fun tap(): Boolean = false
}

/** Two fingers the canvas handed to a layer edit, as the segment between them in source pixels. */
interface CanvasPinch {
    fun moveTo(fingers: Segment)

    fun end()

    fun cancel()
}

/** A layer's shape while a drag changes it. */
data class LiveLayer(
    val id: LayerId,
    val shape: LayerShape,
)

/** A turn so far: [shape], which has all the rest of the change, [degrees] clockwise in source pixels about [pivot]. */
data class LiveTurn(
    val shape: LayerShape,
    val pivot: Point,
    val degrees: Float,
)

/**
 * Areas and layer edits in progress: Compose state only, so a drag is drawn at frame rate and reaches the ViewModel
 * once, on lift. Polygon corners stay here between taps until the polygon closes.
 */
@Stable
class CanvasEditState {
    /** A new area being dragged out. */
    var area by mutableStateOf<RegionPrimitive?>(null)

    /** The layers a drag changes, as it has them. */
    var layers by mutableStateOf(emptyList<LiveLayer>())

    /** The last edit handed to the ViewModel, a brush stroke too, until the ViewModel's document has it. */
    var committed by mutableStateOf<CommittedEdit?>(null)

    var turn by mutableStateOf<LiveTurn?>(null)

    var guides by mutableStateOf(emptyList<Segment>())

    /** The drag has gone past the touch slop, so a finger resting on a layer does not hide its frame. */
    var carried by mutableStateOf(false)

    /** The finger is turning the layer by its rotate knob. */
    var knobHeld by mutableStateOf(false)

    /** Counts the taps on the transform menu's keys, which change the layer without a drag. */
    var keySteps by mutableIntStateOf(0)

    /** A drag, a pinch or a dial is changing layers, so their frames give way to what lies under them. */
    val hidesFrame: Boolean get() = carried && layers.isNotEmpty()

    val polygon = mutableStateListOf<Point>()
    var polygonFinger by mutableStateOf<Point?>(null)

    /** Why a drag on the selected layer was refused, until the options row shows it. */
    var refusedDrag by mutableStateOf<UnavailableReason?>(null)

    /** Ends the coast of a dial let go of at speed, set while one runs. */
    internal var onCoastLand: (() -> Unit)? = null

    /** An area or a layer edit is drawn live, from the drag until the ViewModel takes it. */
    val dragging: Boolean get() = area != null || layers.isNotEmpty()

    /** The area a drag draws, or the polygon once it has enough corners to fill. */
    val shownArea: RegionPrimitive?
        get() = area ?: polygon.takeIf { it.size >= MIN_CORNERS }?.let { RegionPrimitive.Polygon(it.toList()) }

    /** The layer [id] as the canvas shows it over [recorded], with an edit the ViewModel does not have yet. */
    fun shapeOf(
        id: LayerId,
        recorded: Document,
    ): LayerShape? = layers.firstOrNull { it.id == id }?.shape ?: (pendingOver(recorded)?.document ?: recorded).layer(id)?.shape

    /** How far the canvas shows the selected layer turned past [recorded], clockwise in source pixels. */
    fun turnedPast(recorded: Document): Float = turn?.degrees ?: pendingOver(recorded)?.turned ?: 0f

    private fun pendingOver(recorded: Document) = committed?.takeIf { it.over == recorded }

    /** Ends a dial's coast where it is, so that what comes next finds its change in the document. */
    fun landCoast() {
        onCoastLand?.invoke()
    }

    fun clearDrag() {
        carried = false
        knobHeld = false
        area = null
        layers = emptyList()
        turn = null
        guides = emptyList()
        polygonFinger = null
    }
}

/**
 * One change of the place, size and angle of the layer [id], by its rotate handle, a dial or two fingers. It is drawn live
 * from the layer's shape at the start and handed to [onTransform] once at the end.
 */
internal class TransformEdit(
    private val document: Document,
    private val id: LayerId,
    val start: LayerShape,
    private val editState: CanvasEditState,
    private val onTransform: (LayerId, LayerTransform) -> Unit,
) {
    private var change = LayerTransform()
    private var shape = start

    fun show(next: LayerTransform) {
        val pivot = start.rotationPivot() ?: return
        change = next
        shape = start.transformed(next)
        editState.turn = LiveTurn(start.transformed(next.copy(degrees = 0f)), pivot + next.delta, next.degrees)
        editState.layers = listOf(LiveLayer(id, shape))
    }

    fun end() {
        // Another tool or a second drag may have taken the canvas since
        val shown = editState.layers.singleOrNull()?.shape == shape
        if (!shown) return
        editState.clearDrag()
        if (shape == start) return
        editState.committed = CommittedEdit(document.with(listOf(LiveLayer(id, shape))), document, change.degrees)
        onTransform(id, change)
    }

    fun cancel() = editState.clearDrag()
}

/** A handle of the selected layer, with what dragging it does. [knob] is where it is drawn and caught. */
sealed interface EditHandle {
    val knob: Point

    /** A corner or side of the layer's box, which goes with the finger. [at] is the point of the box it stands for. */
    data class Edges(
        val edges: Set<BoxEdge>,
        val at: Point,
        override val knob: Point,
    ) : EditHandle

    /** Corner [index] of a polygon whose corners are being edited. A drag moves it and a tap marks it for Remove corner. */
    data class Corner(
        val index: Int,
        override val knob: Point,
    ) : EditHandle

    /** The middle of the polygon side after corner [afterIndex]. A drag adds a corner there. */
    data class Middle(
        val afterIndex: Int,
        override val knob: Point,
    ) : EditHandle

    /**
     * A corner of a stroke layer's, an added image's or a text's box, which scales the whole layer, widths included, about the
     * [anchor] corner across from it. [corner] is the box corner the handle stands for.
     */
    data class Scale(
        val corner: Point,
        val anchor: Point,
        override val knob: Point,
    ) : EditHandle

    /**
     * The rotate handle on a stem out from the middle of the outline's top side at [base]. Dragging it turns the layer
     * about [pivot], its [rotationPivot].
     */
    data class Rotate(
        val pivot: Point,
        val base: Point,
        override val knob: Point,
    ) : EditHandle
}

/**
 * Frame 10's outline around a layer, in source pixels: the white line at [corners] and the ink ring outside it at
 * [keyline], with the handles. A polygon whose corners are being edited has its own corners here and no keyline.
 */
data class EditOutline(
    val corners: List<Point>,
    val keyline: List<Point>,
    val handles: List<EditHandle>,
) {
    /** The outline with only the handles that [locks] leave to fingers. Corners being edited stay. */
    fun unlocked(locks: Set<TransformControl>): EditOutline =
        copy(
            handles =
                handles.filterNot { handle ->
                    when (handle) {
                        is EditHandle.Edges, is EditHandle.Scale -> TransformControl.Size in locks
                        is EditHandle.Rotate -> TransformControl.Angle in locks
                        is EditHandle.Corner, is EditHandle.Middle -> false
                    }
                },
        )

    /** The outline turned [degrees] clockwise about [pivot], which a rotate drag draws so the knob stays under the finger. */
    fun turned(
        pivot: Point,
        degrees: Float,
    ): EditOutline {
        fun Point.turn() = turnedAbout(pivot, degrees)
        return EditOutline(
            corners.map { it.turn() },
            keyline.map { it.turn() },
            handles.map { handle ->
                when (handle) {
                    is EditHandle.Edges -> {
                        handle.copy(at = handle.at.turn(), knob = handle.knob.turn())
                    }

                    is EditHandle.Corner -> {
                        handle.copy(knob = handle.knob.turn())
                    }

                    is EditHandle.Middle -> {
                        handle.copy(knob = handle.knob.turn())
                    }

                    is EditHandle.Scale -> {
                        handle.copy(
                            corner = handle.corner.turn(),
                            anchor = handle.anchor.turn(),
                            knob = handle.knob.turn(),
                        )
                    }

                    is EditHandle.Rotate -> {
                        handle.copy(base = handle.base.turn(), knob = handle.knob.turn())
                    }
                }
            },
        )
    }
}

/**
 * The outline and handles of [shape]. [gap] is frame 10's distance from the layer to its white line and [ring] the
 * further distance to its ink ring, and [stem] the distance from the white line to the rotate knob, all in source
 * pixels. While the sides are not [linked] every layer gets the handles [boxHandles] gives. A linked one has
 * only the corners, which scale it whole. Each of these gets the rotate handle too. With [middleSide], a polygon shows its
 * corners in place of the box, with a middle handle on each side at least that many source pixels long, so short sides
 * do not pile handles on top of each other, and no rotate handle.
 */
fun editOutline(
    shape: LayerShape,
    document: Document,
    gap: Float,
    ring: Float = 0f,
    middleSide: Float? = null,
    stem: Float = 0f,
    linked: Boolean = shape.keepsRatio(),
): EditOutline? {
    val pivot = shape.rotationPivot() ?: return null
    return when (shape) {
        is LayerShape.Region -> {
            val polygon = shape.singlePolygon()
            if (middleSide != null && polygon != null) {
                cornerOutline(polygon.points, middleSide)
            } else {
                val frame = SnapFrame.of(shape.parts, document.imageSize, document.transform)
                regionBox(shape.parts, frame)?.let { box ->
                    EditOutline(
                        box.inflate(gap).corners(frame),
                        box.inflate(gap + ring).corners(frame),
                        boxHandles(box, frame, linked).map { EditHandle.Edges(it.edges, it.position, it.position) } +
                            rotateHandle(pivot, box.inflate(gap), frame, stem),
                    )
                }
            }
        }

        is LayerShape.Stroke -> {
            val frame = SnapFrame.shown(document.imageSize, document.transform)
            shape.strokeBox(frame::toFrame)?.let { boxOutline(it, frame, pivot, gap, ring, stem, linked) }
        }

        is LayerShape.Framed -> {
            val area = shape.area.orEmpty()
            val frame = SnapFrame.of(area, document.imageSize, document.transform)
            regionBox(area, frame)?.let { boxOutline(it, frame, pivot, gap, ring, stem, linked) }
        }
    }
}

private fun rotateHandle(
    pivot: Point,
    outline: Rect,
    frame: SnapFrame,
    stem: Float,
): EditHandle.Rotate {
    val middle = (outline.left + outline.right) / 2f
    return EditHandle.Rotate(pivot, frame.fromFrame(Point(middle, outline.top)), frame.fromFrame(Point(middle, outline.top - stem)))
}

/**
 * The shortest polygon side, in source pixels, that takes a middle handle: one touch target on screen, so handles do
 * not overlap. [viewScale] is dp per source pixel.
 */
fun shortestMiddleSide(viewScale: Float): Float = Sizes.touchTarget.value / viewScale

private fun cornerOutline(
    points: List<Point>,
    middleSide: Float,
): EditOutline {
    val middles =
        sideMiddles(points).mapIndexedNotNull { i, middle ->
            middle.takeIf { points[i].distanceTo(points[(i + 1) % points.size]) >= middleSide }?.let { EditHandle.Middle(i, it) }
        }
    return EditOutline(points, emptyList(), points.mapIndexed(EditHandle::Corner) + middles)
}

/** The outline round [box] of [frame], with the handles on it. */
private fun boxOutline(
    box: Rect,
    frame: SnapFrame,
    pivot: Point,
    gap: Float,
    ring: Float,
    stem: Float,
    linked: Boolean,
): EditOutline {
    val corners = box.corners(frame)
    val knobs = box.inflate(gap).corners(frame)
    val handles =
        when {
            box.width <= 0f || box.height <= 0f -> {
                emptyList()
            }

            linked -> {
                corners.indices.map { i -> EditHandle.Scale(corners[i], corners[(i + 2) % corners.size], knobs[i]) }
            }

            else -> {
                boxHandles(box, frame, linked = false).zip(boxHandles(box.inflate(gap), frame, linked = false)) { at, knob ->
                    EditHandle.Edges(at.edges, at.position, knob.position)
                }
            }
        }
    return EditOutline(knobs, box.inflate(gap + ring).corners(frame), handles + rotateHandle(pivot, box.inflate(gap), frame, stem))
}

private fun LayerShape.withArea(parts: List<RegionPart>): LayerShape =
    when (this) {
        is LayerShape.Region -> copy(parts = parts)
        is LayerShape.Framed -> framedBy(parts.single().primitive as RegionPrimitive.Rectangle)
        is LayerShape.Stroke -> this
    }

private fun Rect.corners(frame: SnapFrame): List<Point> =
    listOf(Point(left, top), Point(right, top), Point(right, bottom), Point(left, bottom)).map(frame::fromFrame)

/**
 * What one finger does with the Select tool, which draws areas, and with the Pointer tool on layers, rebuilt on each
 * recomposition with the current state. [viewScale] is dp per source pixel and [sourceToScreen] maps source to canvas
 * pixels.
 */
class CanvasEdits(
    private val state: EditorUiState.Ready,
    private val editState: CanvasEditState,
    private val viewScale: Float,
    private val density: Float,
    private val sourceToScreen: Matrix,
    private val actions: EditorActions,
) {
    private val document = state.document
    private val tolerance = if (viewScale > 0f) SNAP_DISTANCE_DP / viewScale else 0f
    private val slop = if (viewScale > 0f) HIT_SLOP_DP / viewScale else 0f

    // Half the touch target, so a handle catches a finger anywhere on its hit area
    private val reach = Sizes.touchTarget.value / 2 * density
    private val knobReach = ComponentSizes.editHandleCorner.value / 2 * density

    /** The finger landed. Null leaves it to the tool, so the pointer pans. */
    fun grab(
        screen: Offset,
        source: Point,
    ): CanvasDrag? {
        if (state.tool == EditorTool.Pointer) return layerDrag(screen, source)
        if (state.tool != EditorTool.Select) return null
        if (editState.polygon.isNotEmpty()) return PolygonDrag(source)
        return when (state.selection.shape) {
            SelectionShape.Rectangle, SelectionShape.Ellipse -> ShapeDrag(source)
            SelectionShape.Lasso -> LassoDrag(source)
            SelectionShape.Polygon -> PolygonDrag(source)
        }
    }

    /** A lift without movement that no drag took. With Pointer it picks the layer under the finger, or deselects. */
    fun tap(source: Point) {
        if (state.tool == EditorTool.Pointer) actions.selection.onImageTap(source, viewScale)
    }

    /**
     * Two fingers are down at the ends of [fingers]. While the transform menu is open and one of them is on the layer,
     * they move, resize and turn it. Null leaves them to the view.
     */
    fun pinch(fingers: Segment): CanvasPinch? {
        val selected = state.selection.layer ?: return null
        if (state.tool != EditorTool.Pointer || selected.transform == null) return null
        val recorded = document.layer(selected.id)?.shape ?: return null
        // The first finger may have moved the layer already, and the pinch goes on from there
        val moved = editState.layers.singleOrNull { it.id == selected.id }?.let { recorded.translationTo(it.shape) } ?: Point.Zero
        val start = recorded.translated(moved)
        if (!start.isHit(fingers.start, slop) && !start.isHit(fingers.end, slop)) return null
        val refusal = (selected.edit as? Availability.Unavailable)?.reason
        return when {
            refusal != null -> RefusedDrag(refusal)
            selected.locks.size == TransformControl.entries.size -> RefusedDrag(UnavailableReason.TransformLocked)
            else -> PinchDrag(selected.id, recorded, start, moved, fingers, selected.locks)
        }
    }

    private fun layerDrag(
        screen: Offset,
        source: Point,
    ): CanvasDrag? {
        if (state.selection.group.isNotEmpty()) return groupDrag(source)
        val selected = state.selection.layer ?: return null
        val layer = document.layer(selected.id) ?: return null
        val shape = layer.shape
        val locks = selected.locks
        (selected.edit as? Availability.Unavailable)?.let { return if (shape.isHit(source, slop)) RefusedDrag(it.reason) else null }
        val middleSide = if (selected.corners) shortestMiddleSide(viewScale) else null
        val gap = ComponentSizes.editOutlineLayerGap.value / viewScale
        val outline =
            editOutline(shape, document, gap, middleSide = middleSide, stem = rotateStem(viewScale), linked = selected.linked)
                ?.unlocked(locks)
        val handle = outline?.handles?.nearestTo(screen, inside = shape.isHit(source, 0f))
        if (handle != null) {
            return when (handle) {
                is EditHandle.Rotate -> {
                    TurnDrag(layer.id, shape, handle.pivot, source)
                }

                is EditHandle.Edges -> {
                    resizeDrag(layer.id, shape, handle, handle.at - source, selected.linked)
                }

                is EditHandle.Corner -> {
                    val corners = shape.singlePolygon()?.points ?: return null
                    cornerDrag(layer.id, shape, corners, handle.index, handle.knob - source) {
                        actions.selection.onCornerMark(handle.index)
                    }
                }

                is EditHandle.Middle -> {
                    val corners = shape.singlePolygon()?.points ?: return null
                    val added = insertCorner(corners, handle.afterIndex, handle.knob)
                    cornerDrag(layer.id, shape, added, handle.afterIndex + 1, handle.knob - source) {}
                }

                is EditHandle.Scale -> {
                    val offset = handle.corner - source
                    val diagonal = handle.corner - handle.anchor
                    val length = diagonal.x * diagonal.x + diagonal.y * diagonal.y
                    LayerDrag(layer.id, shape) { finger ->
                        // The finger's reach along the diagonal, so a sideways wobble does not change the size
                        val reach = finger + offset - handle.anchor
                        shape.scaled(handle.anchor, (reach.x * diagonal.x + reach.y * diagonal.y) / length) to emptyList()
                    }
                }
            }
        }
        if (!shape.isHit(source, slop)) return null
        if (locks.holdPlace()) return RefusedDrag(UnavailableReason.TransformLocked)
        val shown = SnapFrame.shown(document.imageSize, document.transform)
        val area =
            shape.area
                ?: return LayerDrag(layer.id, shape) { finger -> shape.translated(shown.unlocked(finger - source, locks)) to emptyList() }
        // A lock holds along the image as shown, where a tilted area's own edges would snap it off that line
        val frame = if (locks.holdAnAxis()) shown else SnapFrame.of(area, document.imageSize, document.transform)
        val targets = targetsIn(frame, setOf(layer.id))?.unlocked(locks)
        return LayerDrag(layer.id, shape) { finger ->
            moveRegion(
                area,
                shown.unlocked(finger - source, locks),
                frame,
                targets,
                tolerance,
            ).let { shape.withArea(it.parts) to it.guides }
        }
    }

    /** Drags one side or corner of the layer's box. Strokes have no edges to line up, so they do not snap. */
    private fun resizeDrag(
        id: LayerId,
        shape: LayerShape,
        handle: EditHandle.Edges,
        offset: Point,
        linked: Boolean,
    ): CanvasDrag? {
        val frame = shape.ownFrame(document.imageSize, document.transform)
        if (shape is LayerShape.Stroke) {
            val box = shape.strokeBox(frame::toFrame) ?: return null
            return LayerDrag(id, shape) { finger -> shape.resized(box, frame, handle.edges, finger + offset) to emptyList() }
        }
        val area = shape.area ?: return null
        val targets = targetsIn(frame, setOf(id))
        return LayerDrag(id, shape) { finger ->
            resizeRegion(
                area,
                frame,
                handle.edges,
                finger + offset,
                targets,
                tolerance,
                linked,
            ).let { shape.withArea(it.parts) to it.guides }
        }
    }

    private fun groupDrag(source: Point): CanvasDrag? {
        val group = state.selection.group.mapNotNull(document::layer)
        return if (group.any { it.shape.isHit(source, slop) }) GroupDrag(group, source) else null
    }

    /**
     * Moves corner [index] of [corners] with the finger, snapped on each axis in the image as shown, as a corner being
     * placed is. A lift reports the corners as a reshape of that corner. A tap runs [tapped] and goes no further, so it
     * never reaches the image and switches the box back.
     */
    private fun cornerDrag(
        id: LayerId,
        start: LayerShape,
        corners: List<Point>,
        index: Int,
        offset: Point,
        tapped: () -> Unit,
    ): CanvasDrag {
        val frame = SnapFrame.shown(document.imageSize, document.transform)
        val targets = targetsIn(frame, setOf(id))
        val style = (start as LayerShape.Region).style
        return LayerDrag(id, start, reshapedCorner = index, tapped = tapped) { finger ->
            moveCorner(corners, index, finger + offset, frame, targets, tolerance).let { polygonRegion(it.points, style) to it.guides }
        }
    }

    private fun targetsIn(
        frame: SnapFrame,
        exclude: Set<LayerId>,
    ): SnapTargets? = if (state.snapToLayers) snapTargetsIn(document, frame, exclude) else null

    /**
     * The handle a finger at [screen] takes. On the shape itself only a finger on a knob takes one, since a thin
     * rectangle's side handle sits within a finger's reach of all of it and the body has to stay movable.
     */
    private fun List<EditHandle>.nearestTo(
        screen: Offset,
        inside: Boolean,
    ): EditHandle? =
        map { it to (sourceToScreen.map(it.knob) - screen).getDistance() }
            .filter { it.second <= if (inside) knobReach else reach }
            .minByOrNull { it.second }
            ?.first

    /**
     * Moves or resizes a layer from its shape at the gesture's start, so a snapped edge never sticks. With
     * [reshapedCorner] the result goes to the ViewModel as a polygon's new corners, that one moved. With [tapped] the
     * drag takes a tap too.
     */
    private inner class LayerDrag(
        private val id: LayerId,
        private val start: LayerShape,
        private val reshapedCorner: Int? = null,
        private val tapped: (() -> Unit)? = null,
        private val shapeAt: (Point) -> Pair<LayerShape, List<Segment>>,
    ) : CanvasDrag {
        override fun moveTo(source: Point) {
            val (shape, guides) = shapeAt(source)
            editState.layers = listOf(LiveLayer(id, shape))
            editState.guides = guides
        }

        override fun end() {
            val shape = editState.layers.singleOrNull()?.shape
            editState.clearDrag()
            if (shape == null || shape == start) return
            val corners = if (reshapedCorner != null) shape.singlePolygon()?.points ?: return else null
            editState.committed = CommittedEdit(document.with(listOf(LiveLayer(id, shape))), document)
            if (corners != null && reshapedCorner != null) {
                actions.selection.onLayerReshape(id, corners, reshapedCorner)
            } else {
                actions.selection.onLayerChange(id, shape)
            }
        }

        override fun tap(): Boolean {
            val tapped = tapped ?: return false
            editState.clearDrag()
            tapped()
            return true
        }

        override fun cancel() = editState.clearDrag()
    }

    private fun transformEdit(
        id: LayerId,
        start: LayerShape,
    ) = TransformEdit(document, id, start, editState, actions.selection.onLayerTransform)

    /** Turns a layer about [pivot] by the angle the finger has swept since [grab], with no snap. */
    private inner class TurnDrag(
        id: LayerId,
        start: LayerShape,
        private val pivot: Point,
        grab: Point,
    ) : CanvasDrag {
        private val from = (grab - pivot).degrees()
        private val edit = transformEdit(id, start)

        override fun moveTo(source: Point) {
            editState.knobHeld = true
            edit.show(LayerTransform(degrees = halfTurnRange((source - pivot).degrees() - from)))
        }

        override fun end() = edit.end()

        // The knob sits off the layer, so a tap passed on would clear the selection
        override fun tap(): Boolean {
            edit.cancel()
            return true
        }

        override fun cancel() = edit.cancel()
    }

    /**
     * Two fingers on a layer, which follows them from [begun], the shape it had when the second one landed. That is
     * [recorded] moved by [moved].
     */
    private inner class PinchDrag(
        id: LayerId,
        recorded: LayerShape,
        private val begun: LayerShape,
        private val moved: Point,
        private val from: Segment,
        private val locks: Set<TransformControl>,
    ) : CanvasPinch {
        private val shown = SnapFrame.shown(document.imageSize, document.transform)
        private val edit = transformEdit(id, recorded)

        override fun moveTo(fingers: Segment) {
            val change = begun.pinched(from, fingers, locks, shown)
            edit.show(change.copy(delta = change.delta + moved))
        }

        override fun end() = edit.end()

        override fun cancel() = edit.cancel()
    }

    /** Moves every layer of [group] together, snapped by the box round them in the image as shown. */
    private inner class GroupDrag(
        private val group: List<Layer>,
        private val from: Point,
    ) : CanvasDrag {
        private val frame = SnapFrame.shown(document.imageSize, document.transform)
        private val box = groupBox(group.map { it.shape }, frame)
        private val targets = targetsIn(frame, group.mapTo(mutableSetOf()) { it.id })
        private var delta = Point.Zero

        override fun moveTo(source: Point) {
            val move = moveGroup(box, source - from, frame, targets, tolerance)
            delta = move.delta
            editState.layers = group.map { LiveLayer(it.id, it.shape.translated(delta)) }
            editState.guides = move.guides
        }

        override fun end() {
            val moved = document.with(editState.layers)
            editState.clearDrag()
            if (delta == Point.Zero) return
            editState.committed = CommittedEdit(moved, document)
            actions.selection.onGroupMove(delta)
        }

        override fun cancel() = editState.clearDrag()
    }

    /** Takes a drag on a layer that a lock holds, so it neither moves the view nor refuses silently. */
    private inner class RefusedDrag(
        private val reason: UnavailableReason,
    ) : CanvasDrag,
        CanvasPinch {
        override fun moveTo(source: Point) = Unit

        override fun moveTo(fingers: Segment) = Unit

        override fun end() {
            editState.clearDrag()
            editState.refusedDrag = reason
        }

        override fun cancel() = editState.clearDrag()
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
        private val targets = targetsIn(frame, exclude = emptySet())

        override fun moveTo(source: Point) {
            val snap = drawnPrimitive(state.selection.shape, anchor, source, frame, targets, tolerance, state.selection.drawsSquare)
            editState.area = snap.primitive
            editState.guides = snap.guides
        }

        override fun end() = finish(editState.area)

        override fun cancel() = editState.clearDrag()
    }

    private inner class LassoDrag(
        start: Point,
    ) : CanvasDrag {
        // Its toList shares the points instead of copying them all on every move
        private val points = mutableStateListOf(start)

        override fun moveTo(source: Point) {
            if ((sourceToScreen.map(source) - sourceToScreen.map(points.last())).getDistance() < LASSO_STEP_DP * density) return
            points += source
            editState.area = RegionPrimitive.Lasso(points.toList())
        }

        override fun end() = finish(RegionPrimitive.Lasso(points.toList()))

        override fun cancel() = editState.clearDrag()
    }

    /** Hands an area with some area to the ViewModel, and keeps it drawn until it is recorded. */
    private fun finish(primitive: RegionPrimitive?) {
        editState.clearDrag()
        if (primitive == null || !primitive.hasArea()) return
        editState.committed = document.draw(state.areaShape(primitive), state.current)?.let { CommittedEdit(it.document, document) }
        actions.selection.onRegionDraw(primitive)
    }

    /**
     * Frame 8's polygon: each lift places a corner where the finger is, snapped on each axis, and a corner placed on
     * the first one closes the polygon once it has three.
     */
    private inner class PolygonDrag(
        start: Point,
    ) : CanvasDrag {
        private val frame = SnapFrame.shown(document.imageSize, document.transform)
        private val targets = targetsIn(frame, exclude = emptySet())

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
        }
    }

    private companion object {
        /** Lasso points closer than this on screen add nothing. */
        const val LASSO_STEP_DP = 2f
    }
}

/** A new area as the layer it becomes, in the style picked for new layers. */
internal fun EditorUiState.Ready.areaShape(area: RegionPrimitive): LayerShape =
    LayerShape.Region(listOf(RegionPart(CombineOp.Add, area)), newLayerStyle)

/** This document with [layers] as a drag has them. */
internal fun Document.with(layers: List<LiveLayer>): Document =
    layers.fold(this) { document, live -> document.updateLayer(live.id) { it.copy(shape = live.shape) } }

/** A polygon closes, and fills while it is drawn, from this many corners. */
private const val MIN_CORNERS = 3

/**
 * The stem from the outline to the rotate knob in source pixels, at [viewScale] dp per source pixel. A touch target
 * long, so the knob's hit area ends where the hit area of the side handle under it starts.
 */
fun rotateStem(viewScale: Float): Float = if (viewScale > 0f) Sizes.touchTarget.value / viewScale else 0f

private fun Point.degrees(): Float = atan2(y, x) * 180f / PI.toFloat()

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
