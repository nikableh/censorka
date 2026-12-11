package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.template.TemplateLayer

/** The template picker, frames 21 and 41, and the chips of frames 22 and 23. */
data class TemplatesState(
    /** Templates saved from an image of this size, in saved order. */
    val fitting: List<TemplateRow> = emptyList(),
    /** The rest, which cannot be applied. */
    val otherSizes: List<TemplateRow> = emptyList(),
    val offer: TemplateOffer? = null,
    val review: TemplateReview? = null,
)

data class TemplateRow(
    val id: String,
    val name: String,
    val imageSize: ImageSize,
    /** In the template's relative geometry, for the row's thumbnail. */
    val layers: List<TemplateLayer>,
    val apply: Availability,
) {
    val layerCount: Int get() = layers.size
}

/** Frame 22. A saved template fits the image that just opened. */
data class TemplateOffer(
    val templateId: String,
    val name: String,
)

/** Frame 23. Layers from a template wait for Done. */
data class TemplateReview(
    val templateName: String,
    val layerCount: Int,
)
