package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.Remains
import moe.nikableh.censorka.domain.geometry.Stretch
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.geometry.boxAround
import moe.nikableh.censorka.domain.geometry.sweepAlong
import moe.nikableh.censorka.domain.geometry.thickness
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Unique within one image's history. */
data class LayerId(
    val value: Long,
)

/** Names an added image's file in the draft. */
data class ImageId(
    val value: String,
)

enum class LayerKind {
    Stroke,
    Region,
    Image,
    Text,
}

/**
 * One layer over the photo, a redaction, an added image or a text. Geometry is in source image pixels, so it does not depend on
 * the view or on the image transform.
 * Its look is in its [shape]: each brush stroke and each region keeps the style it was drawn in.
 *
 * A null [name] means the default name, which the app builds from [kind] and [number], like "Stroke 3". [number]
 * counts per kind and is never reused within one image, so deleting Stroke 2 leaves Stroke 3 as it was.
 */
data class Layer(
    val id: LayerId,
    val number: Int,
    val shape: LayerShape,
    val name: String? = null,
    val hidden: Boolean = false,
    val locked: Boolean = false,
    /** Editor only, from 0 to 1. Export draws every layer fully opaque. */
    val previewOpacity: Float = 1f,
) {
    val kind: LayerKind
        get() =
            when (shape) {
                is LayerShape.Stroke -> LayerKind.Stroke
                is LayerShape.Region -> LayerKind.Region
                is LayerShape.Image -> LayerKind.Image
                is LayerShape.Text -> LayerKind.Text
            }

    val ref: LayerRef get() = LayerRef(kind, number, name)

    companion object {
        /** Long enough for any label someone types, short enough that a pasted paragraph does not become a row. */
        const val MAX_NAME_LENGTH: Int = 64
    }
}

/** What a history label needs to name a layer as it was at that step. */
data class LayerRef(
    val kind: LayerKind,
    val number: Int,
    val name: String?,
)

sealed interface LayerShape {
    /** The plain shapes this one draws as, bottom first, each with what was erased from it. */
    val sections: List<MergedPart>

    /**
     * Brush strokes, each path one finger's line with its own width, caps and style.
     *
     * [merged] holds what Merge down put together, each shape as it was drawn, bottom first and below every one of
     * [paths]. Those are what was painted and erased since, so with merged parts there may be none, or an erase first.
     */
    data class Stroke(
        val paths: List<StrokePath>,
        val merged: List<MergedPart> = emptyList(),
    ) : LayerShape {
        init {
            require(paths.isNotEmpty() || merged.isNotEmpty()) { "A stroke has a path" }
            require(merged.isNotEmpty() || !paths.first().erases) { "A stroke starts with a painted path" }
            require(merged.none { it.shape is Framed }) { "What has its own pixels is a layer of its own" }
        }

        val hasErases: Boolean get() = paths.any { it.erases } || merged.any { it.hasErases }

        /** The brush strokes of [paths], without the erases between them. */
        val painted: List<StrokePath> get() = if (paths.any { it.erases }) paths.filterNot { it.erases } else paths

        /**
         * A part for each of [merged], in that order, then one for the strokes painted since. An erase goes into every
         * part it reaches that was there before it. Kept, since a finger that erases asks the same layer on every move.
         */
        override val sections: List<MergedPart> by lazy {
            if (merged.isEmpty()) {
                listOf(MergedPart(this))
            } else {
                val erases = paths.filter { it.erases }
                val since = paths.dropWhile { it.erases }
                merged.map { it.erasedBy(erases) } + if (since.isEmpty()) emptyList() else listOf(MergedPart(Stroke(since)))
            }
        }

        /** How thick the thickest brush stroke is, which blur and pixelate go by. 0 when areas are all there is. */
        val widest: Float
            get() = max(painted.maxOfOrNull { it.thickness } ?: 0f, merged.maxOfOrNull { (it.shape as? Stroke)?.widest ?: 0f } ?: 0f)

        /** How many strokes the layer reads as. A merged area counts as one. */
        val strokeCount: Int get() = painted.size + merged.sumOf { (it.shape as? Stroke)?.strokeCount ?: 1 }

        /** A merged area has no width, so a layer that holds one has none to show. */
        val holdsArea: Boolean get() = merged.any { it.shape is Region }

        companion object {
            fun single(
                points: List<Point>,
                width: Float,
                caps: EndCaps,
                style: RedactionStyle = RedactionStyle.Solid(),
            ) = Stroke(listOf(StrokePath(points, width, caps, style)))
        }
    }

    /** A region built from primitives in order, drawn in one [style]. The first part is always [CombineOp.Add]. */
    data class Region(
        val parts: List<RegionPart>,
        val style: RedactionStyle = RedactionStyle.Solid(),
    ) : LayerShape {
        override val sections: List<MergedPart> get() = listOf(MergedPart(this))

        /** The shape the user started with, which names the region in history. */
        val firstShape: SelectionShape get() = parts.first().primitive.selectionShape

        /** The first shape was drawn as Square or Circle, so the region is named that way. */
        val firstSquare: Boolean get() = parts.first().primitive.square
    }

    /** Something with pixels of its own, laid over the photo inside a [frame] and stretched to it. */
    sealed interface Framed : LayerShape {
        val frame: RegionPrimitive.Rectangle

        /** Its rows run up the frame, so one added while the photo is shown mirrored reads the right way round. */
        val flipped: Boolean

        /** All it may draw on, which can be more than its [frame]. */
        val reach: RegionPrimitive.Rectangle get() = frame

        override val sections: List<MergedPart> get() = listOf(MergedPart(this))

        fun framedBy(frame: RegionPrimitive.Rectangle): Framed
    }

    /**
     * Another image laid over the photo. The draft keeps its file as it was added and every render reads that again at
     * the size [frame] has now, so no resize ever costs it quality.
     */
    data class Image(
        val id: ImageId,
        /** The image's own size in pixels. */
        val size: ImageSize,
        override val frame: RegionPrimitive.Rectangle,
        override val flipped: Boolean = false,
    ) : Framed {
        override fun framedBy(frame: RegionPrimitive.Rectangle): Image = copy(frame = frame)
    }

    /**
     * [words] in lines, each ended by a line break alone. [frame] is the box the platform measured for them, kept here so
     * that a text keeps its place when its font is gone. Outline and shadow may reach past it.
     */
    data class Text(
        val words: String,
        val look: TextLook,
        /** The height of the letters' em in image pixels. */
        val size: Float,
        override val frame: RegionPrimitive.Rectangle,
        override val flipped: Boolean = false,
        /** How many times as wide as their font has them the letters are. */
        val stretch: Float = 1f,
    ) : Framed {
        override val reach: RegionPrimitive.Rectangle
            get() {
                val out = look.overhang * size * 2
                // A blurred shadow spreads evenly, by the mean of both ways
                val blurred = sqrt(stretch)
                return frame.copy(width = frame.width + out * max(stretch, blurred), height = frame.height + out * max(1f, blurred))
            }

        /** The letters follow their box. */
        override fun framedBy(frame: RegionPrimitive.Rectangle): Text {
            val down = frame.height / this.frame.height
            val uneven = frame.width / this.frame.width / down
            return copy(
                frame = frame,
                size = if (down == 1f) size else size * down,
                stretch = if (abs(uneven - 1f) < SAME_RATIO) stretch else stretch * uneven,
            )
        }

        private companion object {
            /** Floats put the ratio of a box scaled evenly this near to what it was. */
            const val SAME_RATIO = 1e-4f
        }
    }
}

/** The shape as an area: the parts of a region or the frame of what has its own pixels. Null for brush strokes. */
val LayerShape.area: List<RegionPart>?
    get() =
        when (this) {
            is LayerShape.Stroke -> null
            is LayerShape.Region -> parts
            is LayerShape.Framed -> listOf(RegionPart(CombineOp.Add, frame))
        }

/**
 * One finger's line. [width] is in image pixels and [caps] shape its start and end. Flat caps
 * slide a square along the points, see `sweep`, turned [stampDegrees] clockwise from the source axes. A layer stretched
 * more one way than the other stretches the brush too, turned square or circle and all, and then [stretch] says how and [width] is
 * the brush's shorter side. [style]
 * is the one it was drawn in, and nothing changes it. Null is an erase, which uncovers what the paths before it in its
 * layer cover and changes nothing else about them. A path after it covers again.
 */
data class StrokePath(
    val points: List<Point>,
    val width: Float,
    val caps: EndCaps,
    val style: RedactionStyle? = RedactionStyle.Solid(),
    val stampDegrees: Float = 0f,
    val stretch: Stretch? = null,
) {
    val erases: Boolean get() = style == null

    // Kept, since every render and every tap asks for them, and a layer keeps its paths from one edit to the next
    internal val swept: List<FloatArray> by lazy { sweepAlong() }
    internal val box: Rect? by lazy { boxAround() }
}

/**
 * A shape that Merge down put into a stroke layer, as it was drawn: brush strokes or an area, with no merged parts
 * of its own. [erases] took parts off an area later. Brush strokes hold theirs among their own paths, where one
 * may come between two strokes.
 */
data class MergedPart(
    val shape: LayerShape,
    val erases: List<StrokePath> = emptyList(),
) {
    init {
        require(erases.all { it.erases }) { "Only erases stand beside a merged shape" }
        require(shape !is LayerShape.Stroke || shape.merged.isEmpty()) { "A merged shape holds no merged parts" }
        require(
            erases.isEmpty() || shape is LayerShape.Region,
        ) { "Brush strokes hold their own erases, and only an area has some beside it" }
    }

    val hasErases: Boolean get() = erases.isNotEmpty() || (shape is LayerShape.Stroke && shape.hasErases)

    internal val remains by lazy { Remains(this) }

    /** This part with those of [later] that reach it. */
    internal fun erasedBy(later: List<StrokePath>): MergedPart {
        if (later.isEmpty()) return this
        val bounds = shape.bounds()?.inflate(1f) ?: return this
        val reaching = later.filter { it.bounds()?.inflate(1f)?.meets(bounds) == true }
        return when {
            reaching.isEmpty() -> this
            shape is LayerShape.Stroke -> MergedPart(shape.copy(paths = shape.paths + reaching))
            else -> copy(erases = erases + reaching)
        }
    }
}

/** These parts as one shape, which is the shape itself for a single one with no erases beside it. */
internal fun List<MergedPart>.asShape(): LayerShape =
    singleOrNull()?.takeIf { it.erases.isEmpty() }?.shape ?: LayerShape.Stroke(emptyList(), merged = this)

/** This shape with [upper] above it in one stroke layer. Each part keeps its place, its style and what was erased from it. */
fun LayerShape.mergedWith(upper: LayerShape): LayerShape.Stroke = LayerShape.Stroke(emptyList(), merged = sections + upper.sections)

/** The styles the shape draws in, each once, in the order they first appear. What has its own pixels has none. */
val LayerShape.styles: List<RedactionStyle>
    get() =
        when (this) {
            is LayerShape.Stroke -> (merged.flatMap { it.shape.styles } + paths.mapNotNull { it.style }).distinct()
            is LayerShape.Region -> listOf(style)
            is LayerShape.Framed -> emptyList()
        }

/**
 * The shape cut into parts of one style each, in drawing order: a region whole, a stroke layer one part per run of
 * paths in one style, so a solid stroke drawn after a blur one stays on top of it. An erase breaks no run and is in each
 * one it reaches. A merged layer gives the parts of each of its shapes. What has its own pixels is one part with no style.
 */
fun LayerShape.styleRuns(): List<Pair<RedactionStyle?, LayerShape>> =
    when (this) {
        is LayerShape.Framed -> {
            listOf(null to this)
        }

        is LayerShape.Region -> {
            listOf(style to this)
        }

        is LayerShape.Stroke -> {
            if (merged.isEmpty()) pathRuns() else sections.flatMap { it.styleRuns() }
        }
    }

/** Only an area has erases beside it, and it has one style. */
internal fun MergedPart.styleRuns(): List<Pair<RedactionStyle?, LayerShape>> =
    if (erases.isEmpty()) shape.styleRuns() else listOf(shape.styles.single() to listOf(this).asShape())

private fun LayerShape.Stroke.pathRuns(): List<Pair<RedactionStyle, LayerShape>> {
    var run = 0
    var last = paths.first().style
    return partsBy { path ->
        if (path.style != last) run++
        last = path.style
        run
    }.mapNotNull { part ->
        part.paths
            .first()
            .style
            ?.let { it to part }
    }
}

/**
 * The brush strokes of a layer with no merged parts in one part per [key], in the order the parts start. An erase goes into every part it reaches that
 * has a stroke before it, so each part alone shows what is left of its strokes.
 */
internal fun <K> LayerShape.Stroke.partsBy(key: (StrokePath) -> K): List<LayerShape.Stroke> {
    class Part(
        var reach: Rect?,
        val paths: MutableList<StrokePath> = mutableListOf(),
    )
    val parts = LinkedHashMap<K, Part>()
    // Only an erase asks how far a part reaches
    val measured = hasErases
    for (path in paths) {
        val reach = if (measured) path.bounds()?.inflate(1f) else null
        if (path.erases) {
            for (part in parts.values) if (reach != null && part.reach?.meets(reach) == true) part.paths += path
        } else {
            val part = parts.getOrPut(key(path)) { Part(reach) }
            part.reach = if (reach == null) part.reach else part.reach?.union(reach) ?: reach
            part.paths += path
        }
    }
    return parts.values.map { copy(paths = it.paths) }
}

/** The shape without what erases took off it. A region has no erases. */
fun LayerShape.withoutErases(): LayerShape =
    when {
        this !is LayerShape.Stroke || !hasErases -> this
        merged.isEmpty() -> copy(paths = painted)
        else -> sections.map { MergedPart(it.shape.withoutErases()) }.asShape()
    }

/** The part of the shape drawn in [style], or null when nothing of it is. */
fun LayerShape.inStyle(style: RedactionStyle): LayerShape? =
    when (this) {
        is LayerShape.Framed -> {
            null
        }

        is LayerShape.Region -> {
            takeIf { it.style == style }
        }

        is LayerShape.Stroke -> {
            val parts = merged.mapNotNull { part -> part.shape.inStyle(style)?.let { part.copy(shape = it) } }
            val strokes = paths.filter { it.style == style }
            if (parts.isEmpty() && strokes.isEmpty()) null else copy(paths = strokes, merged = parts)
        }
    }

/** The same shape with every stroke and region in [style]. What has its own pixels stays as it is. */
fun LayerShape.withStyle(style: RedactionStyle): LayerShape =
    when (this) {
        is LayerShape.Stroke -> {
            copy(
                paths = paths.map { if (it.erases) it else it.copy(style = style) },
                merged = merged.map { it.copy(shape = it.shape.withStyle(style)) },
            )
        }

        is LayerShape.Region -> {
            copy(style = style)
        }

        is LayerShape.Framed -> {
            this
        }
    }

enum class EndCaps {
    Round,
    Flat,
}

enum class CombineOp {
    Add,
    Subtract,
}

enum class SelectionShape {
    Rectangle,
    Ellipse,
    Lasso,
    Polygon,
    ;

    /** Rectangle and Ellipse also draw as Square and Circle, picked by a second tap on their chip. */
    val hasSquareForm: Boolean get() = this == Rectangle || this == Ellipse
}

data class RegionPart(
    val op: CombineOp,
    val primitive: RegionPrimitive,
)

/**
 * Rotations are in degrees, clockwise on screen, about the primitive's centre. A rectangle drawn while the view is
 * turned is turned in image space, so it needs one.
 */
sealed interface RegionPrimitive {
    val selectionShape: SelectionShape

    /** Drawn as Square or Circle, so every resize keeps it 1:1. */
    val square: Boolean

    data class Rectangle(
        val center: Point,
        val width: Float,
        val height: Float,
        val rotationDegrees: Float = 0f,
        override val square: Boolean = false,
    ) : RegionPrimitive {
        override val selectionShape: SelectionShape get() = SelectionShape.Rectangle
    }

    data class Ellipse(
        val center: Point,
        val width: Float,
        val height: Float,
        val rotationDegrees: Float = 0f,
        override val square: Boolean = false,
    ) : RegionPrimitive {
        override val selectionShape: SelectionShape get() = SelectionShape.Ellipse
    }

    /** A closed freehand outline. */
    data class Lasso(
        val points: List<Point>,
    ) : RegionPrimitive {
        override val selectionShape: SelectionShape get() = SelectionShape.Lasso
        override val square: Boolean get() = false
    }

    /** A closed outline through tapped corners. */
    data class Polygon(
        val points: List<Point>,
    ) : RegionPrimitive {
        override val selectionShape: SelectionShape get() = SelectionShape.Polygon
        override val square: Boolean get() = false
    }
}
