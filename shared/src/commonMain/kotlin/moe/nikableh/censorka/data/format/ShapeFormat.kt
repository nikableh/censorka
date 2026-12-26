package moe.nikableh.censorka.data.format

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.MergedPart
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Stretch

// Shapes, styles, points and image size as draft.json writes them, and styles as settings.json writes them too. Every
// class carries its own serial name, because a Kotlin rename must never change the format.

/** Thrown for a value one of the files cannot hold or a file that cannot be read as it stands. */
internal class FormatException(
    message: String,
) : IllegalArgumentException(message)

@Serializable
@SerialName("imageSize")
internal data class ImageSizeDto(
    @SerialName("width") val width: Int,
    @SerialName("height") val height: Int,
)

/** Written as [x, y]. */
@Serializable(with = PointSerializer::class)
internal data class PointDto(
    val x: Float,
    val y: Float,
)

internal object PointSerializer : KSerializer<PointDto> {
    private val delegate = ListSerializer(Float.serializer())

    override val descriptor: SerialDescriptor = SerialDescriptor("point", delegate.descriptor)

    override fun serialize(
        encoder: Encoder,
        value: PointDto,
    ) {
        encoder.encodeSerializableValue(delegate, listOf(value.x, value.y))
    }

    override fun deserialize(decoder: Decoder): PointDto {
        val values = decoder.decodeSerializableValue(delegate)
        if (values.size != 2) throw SerializationException("A point needs 2 numbers, found ${values.size}")
        return PointDto(values[0], values[1])
    }
}

@Serializable
@SerialName("shape")
internal sealed interface ShapeDto {
    /**
     * [paths] are keys into the file's own map of paths, so a path several revisions share is written once. With [merged]
     * parts there may be none.
     */
    @Serializable
    @SerialName("stroke")
    data class Stroke(
        @SerialName("paths") val paths: List<String>,
        @SerialName("merged") val merged: List<MergedPartDto> = emptyList(),
    ) : ShapeDto

    @Serializable
    @SerialName("region")
    data class Region(
        @SerialName("parts") val parts: List<RegionPartDto>,
        @SerialName("style") val style: StyleDto,
    ) : ShapeDto

    /** [id] names the image's file in the draft. Added in version 27. */
    @Serializable
    @SerialName("image")
    data class Image(
        @SerialName("id") val id: String,
        @SerialName("size") val size: ImageSizeDto,
        @SerialName("frame") val frame: PrimitiveDto.Rectangle,
        @SerialName("flipped") val flipped: Boolean = false,
    ) : ShapeDto

    /** [frame] is the box of the words, which the app does not measure again on opening. Added in version 30. */
    @Serializable
    @SerialName("text")
    data class Text(
        @SerialName("words") val words: String,
        @SerialName("look") val look: TextLookDto,
        @SerialName("size") val size: Float,
        @SerialName("frame") val frame: PrimitiveDto.Rectangle,
        @SerialName("flipped") val flipped: Boolean = false,
        @SerialName("stretch") val stretch: Float = 1f,
    ) : ShapeDto
}

/** A shape that was merged into a stroke layer, with the keys of the paths erased from it. */
@Serializable
@SerialName("mergedPart")
internal data class MergedPartDto(
    @SerialName("shape") val shape: ShapeDto,
    @SerialName("erases") val erases: List<String> = emptyList(),
)

/**
 * One stroke path. [width] is in image pixels. An erase has [erases] and no [style], and anything in between is refused, so
 * a style that went missing never uncovers the image.
 */
@Serializable
@SerialName("strokePath")
internal data class StrokePathDto(
    @SerialName("points") val points: List<PointDto>,
    @SerialName("width") val width: Float,
    @SerialName("caps") val caps: CapsDto,
    @SerialName("style") val style: StyleDto? = null,
    @SerialName("erases") val erases: Boolean = false,
    @SerialName("stampDegrees") val stampDegrees: Float = 0f,
    @SerialName("stretch") val stretch: StretchDto? = null,
)

/** How a brush was stretched with its layer. Added in version 32. */
@Serializable
@SerialName("stretch")
internal data class StretchDto(
    @SerialName("times") val times: Float,
    @SerialName("degrees") val degrees: Float,
)

@Serializable
@SerialName("caps")
internal enum class CapsDto {
    @SerialName("round")
    Round,

    @SerialName("flat")
    Flat,
}

@Serializable
@SerialName("regionPart")
internal data class RegionPartDto(
    @SerialName("op") val op: CombineOpDto,
    @SerialName("primitive") val primitive: PrimitiveDto,
)

@Serializable
@SerialName("combineOp")
internal enum class CombineOpDto {
    @SerialName("add")
    Add,

    @SerialName("subtract")
    Subtract,
}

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
        @SerialName("square") val square: Boolean = false,
    ) : PrimitiveDto

    @Serializable
    @SerialName("ellipse")
    data class Ellipse(
        @SerialName("center") val center: PointDto,
        @SerialName("width") val width: Float,
        @SerialName("height") val height: Float,
        @SerialName("rotationDegrees") val rotationDegrees: Float = 0f,
        @SerialName("square") val square: Boolean = false,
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
    /** [color] is "#RRGGBB", so the file reads like the colour picker. */
    @Serializable
    @SerialName("solid")
    data class Solid(
        @SerialName("color") val color: String,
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

// Encode and decode run the same checks, so a file that writes always reads back.

internal fun finite(value: Float): Float {
    if (!value.isFinite()) throw FormatException("Number is not finite")
    return value
}

internal fun ImageSize.toDto(): ImageSizeDto {
    checkImageSize(width, height)
    return ImageSizeDto(width, height)
}

internal fun ImageSizeDto.toDomain(): ImageSize {
    checkImageSize(width, height)
    return ImageSize(width, height)
}

private fun checkImageSize(
    width: Int,
    height: Int,
) {
    if (width <= 0 || height <= 0) throw FormatException("Image size must be positive")
}

internal fun Point.toDto() = PointDto(finite(x), finite(y))

internal fun PointDto.toDomain() = Point(finite(x), finite(y))

internal fun StrokePath.toDto(): StrokePathDto {
    if (points.isEmpty()) throw FormatException("A stroke path has no points")
    return StrokePathDto(
        points = points.map { it.toDto() },
        width = finite(width),
        caps =
            when (caps) {
                EndCaps.Round -> CapsDto.Round
                EndCaps.Flat -> CapsDto.Flat
            },
        style = style?.toDto(),
        erases = erases,
        stampDegrees = finite(stampDegrees),
        stretch = stretch?.let { StretchDto(stretched(it.times), finite(it.degrees)) },
    )
}

internal fun StrokePathDto.toDomain(): StrokePath {
    if (points.isEmpty()) throw FormatException("A stroke path has no points")
    if (erases != (style == null)) throw FormatException("A stroke path has a style or erases")
    return StrokePath(
        points = points.map { it.toDomain() },
        width = finite(width),
        caps =
            when (caps) {
                CapsDto.Round -> EndCaps.Round
                CapsDto.Flat -> EndCaps.Flat
            },
        style = style?.toDomain(),
        stampDegrees = finite(stampDegrees),
        stretch = stretch?.let { Stretch(stretched(it.times), finite(it.degrees)) },
    )
}

// The width is the brush's shorter side, so a stretch only makes it longer
private fun stretched(times: Float): Float {
    if (finite(times) < 1f) throw FormatException("A brush is stretched to nothing")
    return times
}

private fun checkStrokePaths(
    count: Int,
    merged: Int,
) {
    if (count == 0 && merged == 0) throw FormatException("A stroke has no paths")
}

// The domain names a region by its first part, so a region without one cannot exist.
private fun checkRegionStart(firstIsAdd: Boolean?) {
    if (firstIsAdd != true) throw FormatException("A region starts with an added part")
}

// The id becomes a file name, so it must not lead out of the draft
private fun checkImage(
    id: String,
    width: Float,
    height: Float,
) {
    if (id.isEmpty() || !id.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' }) throw FormatException("Bad image id")
    if (width <= 0f || height <= 0f) throw FormatException("An image has no area")
}

private fun checkText(
    words: String,
    size: Float,
    stretch: Float,
    width: Float,
    height: Float,
) {
    if (words.isBlank()) throw FormatException("A text has no words")
    if (finite(size) <= 0f || finite(stretch) <= 0f || width <= 0f || height <= 0f) throw FormatException("A text has no size")
}

/** [pathKey] stores a path and gives its key. */
internal fun LayerShape.toDto(pathKey: (StrokePath) -> String): ShapeDto =
    when (this) {
        is LayerShape.Stroke -> {
            checkStrokePaths(paths.size, merged.size)
            ShapeDto.Stroke(
                paths = paths.map(pathKey),
                merged = merged.map { MergedPartDto(it.shape.toDto(pathKey), it.erases.map(pathKey)) },
            )
        }

        is LayerShape.Region -> {
            checkRegionStart(parts.firstOrNull()?.let { it.op == CombineOp.Add })
            ShapeDto.Region(parts.map { it.toDto() }, style.toDto())
        }

        is LayerShape.Image -> {
            checkImage(id.value, frame.width, frame.height)
            ShapeDto.Image(id.value, size.toDto(), frame.toDto(), flipped)
        }

        is LayerShape.Text -> {
            checkText(words, size, stretch, frame.width, frame.height)
            ShapeDto.Text(words, look.toDto(), size, frame.toDto(), flipped, stretch)
        }
    }

/** [pathOf] gives the path a key names. */
internal fun ShapeDto.toDomain(pathOf: (String) -> StrokePath): LayerShape =
    when (this) {
        is ShapeDto.Stroke -> {
            checkStrokePaths(paths.size, merged.size)
            val strokes = paths.map(pathOf)
            if (merged.isEmpty() && strokes.first().erases) throw FormatException("A stroke starts with an erase")
            // The domain throws IllegalArgumentException for a part it cannot hold, which counts as damage too
            LayerShape.Stroke(strokes, merged.map { MergedPart(it.shape.toDomain(pathOf), it.erases.map(pathOf)) })
        }

        is ShapeDto.Region -> {
            checkRegionStart(parts.firstOrNull()?.let { it.op == CombineOpDto.Add })
            LayerShape.Region(parts.map { it.toDomain() }, style.toDomain())
        }

        is ShapeDto.Image -> {
            checkImage(id, frame.width, frame.height)
            LayerShape.Image(ImageId(id), size.toDomain(), frame.toDomain(), flipped)
        }

        is ShapeDto.Text -> {
            checkText(words, size, stretch, frame.width, frame.height)
            LayerShape.Text(words, look.toDomain(), size, frame.toDomain(), flipped, stretch)
        }
    }

private fun CombineOp.toDto(): CombineOpDto =
    when (this) {
        CombineOp.Add -> CombineOpDto.Add
        CombineOp.Subtract -> CombineOpDto.Subtract
    }

private fun CombineOpDto.toDomain(): CombineOp =
    when (this) {
        CombineOpDto.Add -> CombineOp.Add
        CombineOpDto.Subtract -> CombineOp.Subtract
    }

private fun RegionPrimitive.Rectangle.toDto() =
    PrimitiveDto.Rectangle(center.toDto(), finite(width), finite(height), finite(rotationDegrees), square)

private fun PrimitiveDto.Rectangle.toDomain() =
    RegionPrimitive.Rectangle(center.toDomain(), finite(width), finite(height), finite(rotationDegrees), square)

private fun RegionPart.toDto() =
    RegionPartDto(
        op = op.toDto(),
        primitive =
            when (val p = primitive) {
                is RegionPrimitive.Rectangle -> {
                    p.toDto()
                }

                is RegionPrimitive.Ellipse -> {
                    PrimitiveDto.Ellipse(p.center.toDto(), finite(p.width), finite(p.height), finite(p.rotationDegrees), p.square)
                }

                is RegionPrimitive.Lasso -> {
                    PrimitiveDto.Lasso(p.points.map { it.toDto() })
                }

                is RegionPrimitive.Polygon -> {
                    PrimitiveDto.Polygon(p.points.map { it.toDto() })
                }
            },
    )

private fun RegionPartDto.toDomain() =
    RegionPart(
        op = op.toDomain(),
        primitive =
            when (val p = primitive) {
                is PrimitiveDto.Rectangle -> {
                    p.toDomain()
                }

                is PrimitiveDto.Ellipse -> {
                    RegionPrimitive.Ellipse(p.center.toDomain(), finite(p.width), finite(p.height), finite(p.rotationDegrees), p.square)
                }

                is PrimitiveDto.Lasso -> {
                    RegionPrimitive.Lasso(p.points.map { it.toDomain() })
                }

                is PrimitiveDto.Polygon -> {
                    RegionPrimitive.Polygon(p.points.map { it.toDomain() })
                }
            },
    )

/** Strength is only checked to be finite here. A file that limits its range checks that itself. */
internal fun RedactionStyle.toDto(): StyleDto =
    when (this) {
        is RedactionStyle.Solid -> StyleDto.Solid(formatColor(rgb))
        is RedactionStyle.Blur -> StyleDto.Blur(finite(strength))
        is RedactionStyle.Pixelate -> StyleDto.Pixelate(finite(strength))
        RedactionStyle.SmartFill -> StyleDto.SmartFill
    }

internal fun StyleDto.toDomain(): RedactionStyle =
    when (this) {
        is StyleDto.Solid -> RedactionStyle.Solid(parseColor(color))
        is StyleDto.Blur -> RedactionStyle.Blur(finite(strength))
        is StyleDto.Pixelate -> RedactionStyle.Pixelate(finite(strength))
        StyleDto.SmartFill -> RedactionStyle.SmartFill
    }

private const val MAX_RGB = 0xFFFFFF

internal fun formatColor(rgb: Int): String {
    if (rgb !in 0..MAX_RGB) throw FormatException("Colour is not opaque 0xRRGGBB")
    return "#" + rgb.toString(16).uppercase().padStart(6, '0')
}

internal fun parseColor(text: String): Int {
    val digits = text.removePrefix("#")
    if (text.length != 7 || !text.startsWith('#') || !digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
        throw FormatException("Bad colour $text")
    }
    return digits.toInt(16)
}
