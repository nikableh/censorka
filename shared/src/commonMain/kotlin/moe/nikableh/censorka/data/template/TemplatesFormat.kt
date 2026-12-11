package moe.nikableh.censorka.data.template

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import moe.nikableh.censorka.data.format.FormatException
import moe.nikableh.censorka.data.format.ImageSizeDto
import moe.nikableh.censorka.data.format.ShapeDto
import moe.nikableh.censorka.data.format.StyleDto
import moe.nikableh.censorka.data.format.toDomain
import moe.nikableh.censorka.data.format.toDto
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.template.Template
import moe.nikableh.censorka.domain.template.TemplateLayer

/** templates.json. A file that does not fit this version exactly, or comes from a newer one, cannot be read. */
internal object TemplatesFormat {
    const val FORMAT_VERSION: Int = 1

    private val json =
        Json {
            ignoreUnknownKeys = true
            classDiscriminator = "type"
            encodeDefaults = true
            prettyPrint = true
        }

    /** Returns null when [text] cannot be read. */
    fun decode(text: String): List<Template>? =
        try {
            val version = json.decodeFromString(VersionDto.serializer(), text).formatVersion
            if (version in 1..FORMAT_VERSION) {
                json.decodeFromString(TemplatesFileDto.serializer(), text).templates.map { it.toDomain() }
            } else {
                null
            }
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

    /** Throws [IllegalArgumentException] for a template this format cannot hold, such as a non-finite number. */
    fun encode(templates: List<Template>): String =
        json.encodeToString(
            TemplatesFileDto.serializer(),
            TemplatesFileDto(FORMAT_VERSION, templates.map { it.toDto() }),
        )
}

@Serializable
@SerialName("version")
private class VersionDto(
    @SerialName("formatVersion") val formatVersion: Int,
)

/** Shapes, styles and the image size use the encoding draft.json uses, with geometry relative to the image size. */
@Serializable
@SerialName("templatesFile")
internal data class TemplatesFileDto(
    @SerialName("formatVersion") val formatVersion: Int,
    @SerialName("templates") val templates: List<TemplateDto>,
)

@Serializable
@SerialName("template")
internal data class TemplateDto(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("imageSize") val imageSize: ImageSizeDto,
    @SerialName("layers") val layers: List<TemplateLayerDto>,
)

@Serializable
@SerialName("layer")
internal data class TemplateLayerDto(
    @SerialName("shape") val shape: ShapeDto,
    @SerialName("style") val style: StyleDto,
)

private fun TemplateDto.toDomain() =
    Template(id, name, imageSize.toDomain(), layers.map { TemplateLayer(it.shape.toDomain(), checkStrength(it.style.toDomain())) })

private fun Template.toDto() =
    TemplateDto(id, name, imageSize.toDto(), layers.map { TemplateLayerDto(it.shape.toDto(), checkStrength(it.style).toDto()) })

private fun checkStrength(style: RedactionStyle): RedactionStyle {
    val strength =
        when (style) {
            is RedactionStyle.Blur -> style.strength
            is RedactionStyle.Pixelate -> style.strength
            is RedactionStyle.Solid, RedactionStyle.SmartFill -> return style
        }
    if (strength !in Strength.MIN..Strength.MAX) throw FormatException("Strength $strength is outside 0 to 1")
    return style
}
