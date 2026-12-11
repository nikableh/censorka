package moe.nikableh.censorka.domain.template

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point

sealed interface TemplateFromDocument {
    data class Created(
        val template: Template,
    ) : TemplateFromDocument

    data class Unavailable(
        val reason: UnavailableReason,
    ) : TemplateFromDocument
}

sealed interface TemplateApplied {
    /** [layers] are the added layers, bottom first. */
    data class Applied(
        val document: Document,
        val layers: List<Layer>,
    ) : TemplateApplied

    data class Unavailable(
        val reason: UnavailableReason,
    ) : TemplateApplied
}

/**
 * Builds a template from the visible layers of [document], in order, with geometry relative to its source image
 * size. The name is trimmed.
 */
fun Document.toTemplate(
    name: String,
    id: String,
): TemplateFromDocument {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return TemplateFromDocument.Unavailable(UnavailableReason.TemplateNameEmpty)
    val visible = layers.filterNot { it.hidden }
    if (visible.isEmpty()) return TemplateFromDocument.Unavailable(UnavailableReason.TemplateHasNoLayers)
    require(imageSize.width > 0 && imageSize.height > 0) { "Image size $imageSize is empty" }
    val scale = Scale(imageSize)
    val templateLayers = visible.map { TemplateLayer(scale.toRelative(it.shape), it.style) }
    return TemplateFromDocument.Created(Template(id, trimmed, imageSize, templateLayers))
}

/** A template applies only to an image of the exact pixel size it was saved from. */
fun Template.availabilityFor(size: ImageSize): Availability =
    if (size == imageSize) {
        Availability.Available
    } else {
        Availability.Unavailable(UnavailableReason.TemplateSizeMismatch)
    }

/**
 * Adds every template layer on top of [document], marked for review, with new ids and numbers. The caller records
 * the result as one [moe.nikableh.censorka.domain.history.HistoryLabel.ApplyTemplate] step.
 */
fun Template.applyTo(document: Document): TemplateApplied {
    val availability = availabilityFor(document.imageSize)
    if (availability is Availability.Unavailable) return TemplateApplied.Unavailable(availability.reason)
    val scale = Scale(document.imageSize)
    var result = document
    val added =
        layers.map { templateLayer ->
            val (next, layer) = result.addLayer(scale.toPixels(templateLayer.shape), templateLayer.style, inReview = true)
            result = next
            layer
        }
    return TemplateApplied.Applied(result, added)
}

/** This layer's shape in pixels of an image of [size], where applying the template would put it. */
fun TemplateLayer.shapeIn(size: ImageSize): LayerShape = Scale(size).toPixels(shape)

/** Templates that fit [size] first, then the rest, each group in saved order. */
fun List<Template>.sortedForPicker(size: ImageSize): List<Template> {
    val (fitting, other) = partition { it.imageSize == size }
    return fitting + other
}

private class Scale(
    size: ImageSize,
) {
    private val width = size.width.toFloat()
    private val height = size.height.toFloat()
    private val shorter = size.shorterSide.toFloat()

    fun toRelative(shape: LayerShape): LayerShape = map(shape, { it / width }, { it / height }, { it / shorter })

    fun toPixels(shape: LayerShape): LayerShape = map(shape, { it * width }, { it * height }, { it * shorter })

    private fun map(
        shape: LayerShape,
        x: (Float) -> Float,
        y: (Float) -> Float,
        side: (Float) -> Float,
    ): LayerShape {
        fun Point.scaled() = Point(x(this.x), y(this.y))
        return when (shape) {
            is LayerShape.Stroke -> {
                shape.copy(points = shape.points.map { it.scaled() }, width = side(shape.width))
            }

            is LayerShape.Region -> {
                LayerShape.Region(
                    shape.parts.map { part ->
                        val primitive =
                            when (val p = part.primitive) {
                                is RegionPrimitive.Rectangle -> {
                                    p.copy(center = p.center.scaled(), width = x(p.width), height = y(p.height))
                                }

                                is RegionPrimitive.Ellipse -> {
                                    p.copy(center = p.center.scaled(), width = x(p.width), height = y(p.height))
                                }

                                is RegionPrimitive.Lasso -> {
                                    p.copy(points = p.points.map { it.scaled() })
                                }

                                is RegionPrimitive.Polygon -> {
                                    p.copy(points = p.points.map { it.scaled() })
                                }
                            }
                        RegionPart(part.op, primitive)
                    },
                )
            }
        }
    }
}
