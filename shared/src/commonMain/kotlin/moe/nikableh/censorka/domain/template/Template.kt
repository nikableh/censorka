package moe.nikableh.censorka.domain.template

import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize

/**
 * A named set of layer shapes and styles for images of one size. Geometry is relative: x over the image width, y over
 * the image height, and lengths that do not follow one axis (stroke width) over the shorter side. No pixels, no names
 * and no hidden layers are stored.
 */
data class Template(
    val id: String,
    val name: String,
    val imageSize: ImageSize,
    val layers: List<TemplateLayer>,
) {
    companion object {
        /** The same limit as layer names, for the same reason. */
        const val MAX_NAME_LENGTH: Int = 64
    }
}

data class TemplateLayer(
    val shape: LayerShape,
    val style: RedactionStyle,
)
