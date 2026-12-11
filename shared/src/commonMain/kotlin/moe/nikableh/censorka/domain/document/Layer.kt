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
    /** Set on layers applied from a template until the user taps Done. */
    val inReview: Boolean = false,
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
     * A brush or ruler stroke. A ruler stroke has two points. [width] is in image pixels.
     * [tip] shapes the body and corners, [caps] the start and end.
     */
    data class Stroke(
        val points: List<Point>,
        val width: Float,
        val tip: TipShape,
        val caps: EndCaps,
    ) : LayerShape

    /** A region built from primitives in order. The first part is always [CombineOp.Add]. */
    data class Region(
        val parts: List<RegionPart>,
    ) : LayerShape {
        /** The shape the user started with, which names the region in history. */
        val firstShape: SelectionShape get() = parts.first().primitive.selectionShape
    }
}

enum class TipShape {
    Round,
    Square,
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

    data class Rectangle(
        val center: Point,
        val width: Float,
        val height: Float,
        val rotationDegrees: Float = 0f,
    ) : RegionPrimitive {
        override val selectionShape: SelectionShape get() = SelectionShape.Rectangle
    }

    data class Ellipse(
        val center: Point,
        val width: Float,
        val height: Float,
        val rotationDegrees: Float = 0f,
    ) : RegionPrimitive {
        override val selectionShape: SelectionShape get() = SelectionShape.Ellipse
    }

    /** A closed freehand outline. */
    data class Lasso(
        val points: List<Point>,
    ) : RegionPrimitive {
        override val selectionShape: SelectionShape get() = SelectionShape.Lasso
    }

    /** A closed outline through tapped corners. */
    data class Polygon(
        val points: List<Point>,
    ) : RegionPrimitive {
        override val selectionShape: SelectionShape get() = SelectionShape.Polygon
    }
}
