package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.Point

/** Unique within one image's history. */
data class LayerId(
    val value: Long,
)

enum class LayerKind {
    Stroke,
    Region,
}

/**
 * One redaction. Geometry is in source image pixels, so it does not depend on the view or on the image transform.
 *
 * A null [name] means the default name, which the app builds from [kind] and [number], like "Stroke 3". [number]
 * counts per kind and is never reused within one image, so deleting Stroke 2 leaves Stroke 3 as it was.
 */
data class Layer(
    val id: LayerId,
    val number: Int,
    val shape: LayerShape,
    val style: RedactionStyle,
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
    /**
     * Brush strokes or one ruler bar, each path one finger's line with its own width and caps. Only a stroke the
     * [ruler] drew is a bar with resize handles, since a brush stroke can come out straight too. A bar has one path of
     * two points.
     */
    data class Stroke(
        val paths: List<StrokePath>,
        val ruler: Boolean = false,
    ) : LayerShape {
        init {
            require(paths.isNotEmpty()) { "A stroke has a path" }
            require(!ruler || paths.size == 1) { "A bar has one path" }
        }

        /** The path while there is only one, as a bar always has, or null once a second joined it. */
        val onlyPath: StrokePath? get() = paths.singleOrNull()

        /** The widest path's width, which the width slider shows and scales from. */
        val widest: Float get() = paths.maxOf { it.width }

        companion object {
            fun single(
                points: List<Point>,
                width: Float,
                caps: EndCaps,
                ruler: Boolean = false,
            ) = Stroke(listOf(StrokePath(points, width, caps)), ruler)
        }
    }

    /** A region built from primitives in order. The first part is always [CombineOp.Add]. */
    data class Region(
        val parts: List<RegionPart>,
    ) : LayerShape {
        /** The shape the user started with, which names the region in history. */
        val firstShape: SelectionShape get() = parts.first().primitive.selectionShape

        /** The first shape was drawn as Square or Circle, so the region is named that way. */
        val firstSquare: Boolean get() = parts.first().primitive.square
    }
}

/**
 * One finger's line. [width] is in image pixels and [caps] shape its start and end. Flat caps on anything but a bar
 * slide a square along the points, see `sweepsSquare`.
 */
data class StrokePath(
    val points: List<Point>,
    val width: Float,
    val caps: EndCaps,
)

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
