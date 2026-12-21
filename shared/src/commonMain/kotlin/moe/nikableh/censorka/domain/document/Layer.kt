package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.Remains
import moe.nikableh.censorka.domain.geometry.bounds
import kotlin.math.max

/** Unique within one image's history. */
data class LayerId(
    val value: Long,
)

/** What the default name calls a layer and counts it by. */
enum class LayerKind {
    Stroke,

    /** One stroke the ruler drew. */
    Bar,
    Region,
}

/**
 * One redaction layer. Geometry is in source image pixels, so it does not depend on the view or on the image transform.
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
    val kind: LayerKind get() = shape.kind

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
    val kind: LayerKind

    /** The plain shapes this one draws as, bottom first, each with what was erased from it. */
    val sections: List<MergedPart>

    /**
     * Brush strokes or one ruler bar, each path one finger's line with its own width, caps and style. Only a stroke the
     * [ruler] drew is a bar with resize handles, since a brush stroke can come out straight too. A bar has one path of
     * two points.
     *
     * [merged] holds what Merge down put together, each shape as it was drawn, bottom first and below every one of
     * [paths]. Those are what was painted and erased since, so with merged parts there may be none, or an erase first.
     */
    data class Stroke(
        val paths: List<StrokePath>,
        val ruler: Boolean = false,
        val merged: List<MergedPart> = emptyList(),
    ) : LayerShape {
        init {
            require(paths.isNotEmpty() || merged.isNotEmpty()) { "A stroke has a path" }
            require(merged.isNotEmpty() || !paths.first().erases) { "A stroke starts with a painted path" }
            require(!ruler || (paths.size == 1 && merged.isEmpty())) { "A bar has one path" }
        }

        override val kind: LayerKind get() = if (ruler) LayerKind.Bar else LayerKind.Stroke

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

        /** The path while there is only one, as a bar always has, or null for any more and for a merged layer. */
        val onlyPath: StrokePath? get() = if (merged.isEmpty()) paths.singleOrNull() else null

        /** The widest brush stroke's width, which the width slider shows and scales from. 0 when areas are all there is. */
        val widest: Float
            get() = max(painted.maxOfOrNull { it.width } ?: 0f, merged.maxOfOrNull { (it.shape as? Stroke)?.widest ?: 0f } ?: 0f)

        /** How many strokes the layer reads as. A merged area counts as one. */
        val strokeCount: Int get() = painted.size + merged.sumOf { (it.shape as? Stroke)?.strokeCount ?: 1 }

        /** A merged area has no width, so a layer that holds one has none to show. */
        val holdsArea: Boolean get() = merged.any { it.shape is Region }

        companion object {
            fun single(
                points: List<Point>,
                width: Float,
                caps: EndCaps,
                ruler: Boolean = false,
                style: RedactionStyle = RedactionStyle.Solid(),
            ) = Stroke(listOf(StrokePath(points, width, caps, style)), ruler)
        }
    }

    /** A region built from primitives in order, drawn in one [style]. The first part is always [CombineOp.Add]. */
    data class Region(
        val parts: List<RegionPart>,
        val style: RedactionStyle = RedactionStyle.Solid(),
    ) : LayerShape {
        override val kind: LayerKind get() = LayerKind.Region
        override val sections: List<MergedPart> get() = listOf(MergedPart(this))

        /** The shape the user started with, which names the region in history. */
        val firstShape: SelectionShape get() = parts.first().primitive.selectionShape

        /** The first shape was drawn as Square or Circle, so the region is named that way. */
        val firstSquare: Boolean get() = parts.first().primitive.square
    }
}

/**
 * One finger's line. [width] is in image pixels and [caps] shape its start and end. Flat caps on anything but a bar
 * slide a square along the points, see `sweepsSquare`, turned [stampDegrees] clockwise from the source axes. [style]
 * is the one it was drawn in, and nothing changes it. Null is an erase, which uncovers what the paths before it in its
 * layer cover and changes nothing else about them. A path after it covers again.
 */
data class StrokePath(
    val points: List<Point>,
    val width: Float,
    val caps: EndCaps,
    val style: RedactionStyle? = RedactionStyle.Solid(),
    val stampDegrees: Float = 0f,
) {
    val erases: Boolean get() = style == null
}

/**
 * A shape that Merge down put into a stroke layer, as it was drawn: brush strokes, a bar or an area, with no merged parts
 * of its own. [erases] took parts off a bar or an area later. Brush strokes hold theirs among their own paths, where one
 * may come between two strokes.
 */
data class MergedPart(
    val shape: LayerShape,
    val erases: List<StrokePath> = emptyList(),
) {
    init {
        require(erases.all { it.erases }) { "Only erases stand beside a merged shape" }
        require(shape !is LayerShape.Stroke || shape.merged.isEmpty()) { "A merged shape holds no merged parts" }
        require(erases.isEmpty() || shape !is LayerShape.Stroke || shape.ruler) { "Brush strokes hold their own erases" }
    }

    val hasErases: Boolean get() = erases.isNotEmpty() || (shape is LayerShape.Stroke && shape.hasErases)

    internal val remains by lazy { Remains(this) }

    /** This part with those of [later] that reach it. */
    internal fun erasedBy(later: List<StrokePath>): MergedPart {
        if (later.isEmpty()) return this
        val bounds = shape.bounds()?.inflate(1f) ?: return this
        val reaching = later.filter { it.bounds(ruler = false)?.inflate(1f)?.meets(bounds) == true }
        return when {
            reaching.isEmpty() -> this
            shape is LayerShape.Stroke && !shape.ruler -> MergedPart(shape.copy(paths = shape.paths + reaching))
            else -> copy(erases = erases + reaching)
        }
    }
}

/** These parts as one shape, which is the shape itself for a single one with no erases beside it. */
internal fun List<MergedPart>.asShape(): LayerShape =
    singleOrNull()?.takeIf { it.erases.isEmpty() }?.shape ?: LayerShape.Stroke(emptyList(), merged = this)

/** This shape with [upper] above it in one stroke layer. Each part keeps its place, its style and what was erased from it. */
fun LayerShape.mergedWith(upper: LayerShape): LayerShape.Stroke = LayerShape.Stroke(emptyList(), merged = sections + upper.sections)

/** The styles the shape draws in, each once, in the order they first appear. */
val LayerShape.styles: List<RedactionStyle>
    get() =
        when (this) {
            is LayerShape.Stroke -> (merged.flatMap { it.shape.styles } + paths.mapNotNull { it.style }).distinct()
            is LayerShape.Region -> listOf(style)
        }

/**
 * The shape cut into parts of one style each, in drawing order: a region whole, a stroke layer one part per run of
 * paths in one style, so a solid stroke drawn after a blur one stays on top of it. An erase breaks no run and is in each
 * one it reaches. A merged layer gives the parts of each of its shapes.
 */
fun LayerShape.styleRuns(): List<Pair<RedactionStyle, LayerShape>> =
    when (this) {
        is LayerShape.Region -> {
            listOf(style to this)
        }

        is LayerShape.Stroke -> {
            if (merged.isEmpty()) pathRuns() else sections.flatMap { it.styleRuns() }
        }
    }

/** Only a bar or an area has erases beside it, and either has one style. */
internal fun MergedPart.styleRuns(): List<Pair<RedactionStyle, LayerShape>> =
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
        val reach = if (measured) path.bounds(ruler)?.inflate(1f) else null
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
        is LayerShape.Region -> {
            takeIf { it.style == style }
        }

        is LayerShape.Stroke -> {
            val parts = merged.mapNotNull { part -> part.shape.inStyle(style)?.let { part.copy(shape = it) } }
            val strokes = paths.filter { it.style == style }
            if (parts.isEmpty() && strokes.isEmpty()) null else copy(paths = strokes, merged = parts)
        }
    }

/** The same shape with every stroke and region in [style]. */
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
