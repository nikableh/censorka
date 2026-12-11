package moe.nikableh.censorka.data.template

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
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
    @SerialName("imageWidth") val imageWidth: Int,
    @SerialName("imageHeight") val imageHeight: Int,
    @SerialName("layers") val layers: List<TemplateLayerDto>,
)

@Serializable
@SerialName("layer")
internal data class TemplateLayerDto(
    @SerialName("shape") val shape: ShapeDto,
    @SerialName("style") val style: StyleDto,
)

@Serializable
@SerialName("point")
internal data class PointDto(
    @SerialName("x") val x: Float,
    @SerialName("y") val y: Float,
)

@Serializable
@SerialName("shape")
internal sealed interface ShapeDto {
    @Serializable
    @SerialName("stroke")
    data class Stroke(
        @SerialName("points") val points: List<PointDto>,
        @SerialName("width") val width: Float,
        @SerialName("tip") val tip: TipDto,
        @SerialName("caps") val caps: CapsDto,
    ) : ShapeDto

    @Serializable
    @SerialName("region")
    data class Region(
        @SerialName("parts") val parts: List<RegionPartDto>,
    ) : ShapeDto
}

@Serializable
@SerialName("tip")
internal enum class TipDto {
    @SerialName("round")
    Round,

    @SerialName("square")
    Square,
}

@Serializable
@SerialName("caps")
internal enum class CapsDto {
    @SerialName("round")
    Round,

    @SerialName("flat")
    Flat,
}

@Serializable
@SerialName("op")
internal enum class OpDto {
    @SerialName("add")
    Add,

    @SerialName("subtract")
    Subtract,
}

@Serializable
@SerialName("regionPart")
internal data class RegionPartDto(
    @SerialName("op") val op: OpDto,
    @SerialName("primitive") val primitive: PrimitiveDto,
)

@Serializable
@SerialName("primitive")
internal sealed interface PrimitiveDto {
    @Serializable
    @SerialName("rectangle")
    data class Rectangle(
        @SerialName("center") val center: PointDto,
        @SerialName("width") val width: Float,
        @SerialName("height") val height: Float,
        @SerialName("rotationDegrees") val rotationDegrees: Float = 0f,
    ) : PrimitiveDto

    @Serializable
    @SerialName("ellipse")
    data class Ellipse(
        @SerialName("center") val center: PointDto,
        @SerialName("width") val width: Float,
        @SerialName("height") val height: Float,
        @SerialName("rotationDegrees") val rotationDegrees: Float = 0f,
    ) : PrimitiveDto

    @Serializable
    @SerialName("lasso")
    data class Lasso(
        @SerialName("points") val points: List<PointDto>,
    ) : PrimitiveDto

    @Serializable
    @SerialName("polygon")
    data class Polygon(
        @SerialName("points") val points: List<PointDto>,
    ) : PrimitiveDto
}

@Serializable
@SerialName("style")
internal sealed interface StyleDto {
    @Serializable
    @SerialName("solid")
    data class Solid(
        @SerialName("rgb") val rgb: Int,
    ) : StyleDto

    @Serializable
    @SerialName("blur")
    data class Blur(
        @SerialName("strength") val strength: Float,
    ) : StyleDto

    @Serializable
    @SerialName("pixelate")
    data class Pixelate(
        @SerialName("strength") val strength: Float,
    ) : StyleDto

    @Serializable
    @SerialName("smartFill")
    data object SmartFill : StyleDto
}

private const val MAX_RGB = 0xFFFFFF

private fun finite(value: Float): Float {
    require(value.isFinite()) { "Number $value is not finite" }
    return value
}

private fun strength(value: Float): Float {
    require(value.isFinite() && value in Strength.MIN..Strength.MAX) { "Strength $value is outside 0 to 1" }
    return value
}

private fun rgb(value: Int): Int {
    require(value in 0..MAX_RGB) { "Colour $value is not opaque 0xRRGGBB" }
    return value
}

private fun TemplateDto.toDomain(): Template {
    require(imageWidth > 0 && imageHeight > 0) { "Image size ${imageWidth}x$imageHeight is empty" }
    return Template(id, name, ImageSize(imageWidth, imageHeight), layers.map { TemplateLayer(it.shape.toDomain(), it.style.toDomain()) })
}

private fun Template.toDto(): TemplateDto {
    require(imageSize.width > 0 && imageSize.height > 0) { "Image size $imageSize is empty" }
    return TemplateDto(id, name, imageSize.width, imageSize.height, layers.map { TemplateLayerDto(it.shape.toDto(), it.style.toDto()) })
}

private fun PointDto.toDomain() = Point(finite(x), finite(y))

private fun Point.toDto() = PointDto(finite(x), finite(y))

private fun ShapeDto.toDomain(): LayerShape =
    when (this) {
        is ShapeDto.Stroke -> {
            require(points.isNotEmpty()) { "Stroke has no points" }
            LayerShape.Stroke(
                points = points.map { it.toDomain() },
                width = finite(width),
                tip =
                    when (tip) {
                        TipDto.Round -> TipShape.Round
                        TipDto.Square -> TipShape.Square
                    },
                caps =
                    when (caps) {
                        CapsDto.Round -> EndCaps.Round
                        CapsDto.Flat -> EndCaps.Flat
                    },
            )
        }

        is ShapeDto.Region -> {
            require(parts.firstOrNull()?.op == OpDto.Add) { "Region does not start with an added part" }
            LayerShape.Region(parts.map { it.toDomain() })
        }
    }

private fun LayerShape.toDto(): ShapeDto =
    when (this) {
        is LayerShape.Stroke -> {
            require(points.isNotEmpty()) { "Stroke has no points" }
            ShapeDto.Stroke(
                points = points.map { it.toDto() },
                width = finite(width),
                tip =
                    when (tip) {
                        TipShape.Round -> TipDto.Round
                        TipShape.Square -> TipDto.Square
                    },
                caps =
                    when (caps) {
                        EndCaps.Round -> CapsDto.Round
                        EndCaps.Flat -> CapsDto.Flat
                    },
            )
        }

        is LayerShape.Region -> {
            require(parts.firstOrNull()?.op == CombineOp.Add) { "Region does not start with an added part" }
            ShapeDto.Region(parts.map { it.toDto() })
        }
    }

private fun RegionPartDto.toDomain() =
    RegionPart(
        op =
            when (op) {
                OpDto.Add -> CombineOp.Add
                OpDto.Subtract -> CombineOp.Subtract
            },
        primitive =
            when (val p = primitive) {
                is PrimitiveDto.Rectangle -> {
                    RegionPrimitive.Rectangle(p.center.toDomain(), finite(p.width), finite(p.height), finite(p.rotationDegrees))
                }

                is PrimitiveDto.Ellipse -> {
                    RegionPrimitive.Ellipse(p.center.toDomain(), finite(p.width), finite(p.height), finite(p.rotationDegrees))
                }

                is PrimitiveDto.Lasso -> {
                    RegionPrimitive.Lasso(p.points.map { it.toDomain() })
                }

                is PrimitiveDto.Polygon -> {
                    RegionPrimitive.Polygon(p.points.map { it.toDomain() })
                }
            },
    )

private fun RegionPart.toDto() =
    RegionPartDto(
        op =
            when (op) {
                CombineOp.Add -> OpDto.Add
                CombineOp.Subtract -> OpDto.Subtract
            },
        primitive =
            when (val p = primitive) {
                is RegionPrimitive.Rectangle -> {
                    PrimitiveDto.Rectangle(p.center.toDto(), finite(p.width), finite(p.height), finite(p.rotationDegrees))
                }

                is RegionPrimitive.Ellipse -> {
                    PrimitiveDto.Ellipse(p.center.toDto(), finite(p.width), finite(p.height), finite(p.rotationDegrees))
                }

                is RegionPrimitive.Lasso -> {
                    PrimitiveDto.Lasso(p.points.map { it.toDto() })
                }

                is RegionPrimitive.Polygon -> {
                    PrimitiveDto.Polygon(p.points.map { it.toDto() })
                }
            },
    )

private fun StyleDto.toDomain(): RedactionStyle =
    when (this) {
        is StyleDto.Solid -> RedactionStyle.Solid(rgb(rgb))
        is StyleDto.Blur -> RedactionStyle.Blur(strength(strength))
        is StyleDto.Pixelate -> RedactionStyle.Pixelate(strength(strength))
        StyleDto.SmartFill -> RedactionStyle.SmartFill
    }

private fun RedactionStyle.toDto(): StyleDto =
    when (this) {
        is RedactionStyle.Solid -> StyleDto.Solid(rgb(rgb))
        is RedactionStyle.Blur -> StyleDto.Blur(strength(strength))
        is RedactionStyle.Pixelate -> StyleDto.Pixelate(strength(strength))
        RedactionStyle.SmartFill -> StyleDto.SmartFill
    }
