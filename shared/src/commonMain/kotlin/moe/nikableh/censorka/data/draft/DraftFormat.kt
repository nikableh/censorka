package moe.nikableh.censorka.data.draft

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * The draft.json format. These classes are the file and nothing else. A Kotlin rename must never change the format, so
 * every class, subtype and enum constant carries its own serial name.
 *
 * Each layer revision is stored once in [layers], keyed "id:revision". A step lists the keys of its layers bottom first.
 */
@Serializable
@SerialName("draft")
internal data class DraftFileDto(
    @SerialName("formatVersion") val formatVersion: Int,
    @SerialName("imageSize") val imageSize: ImageSizeDto,
    @SerialName("source") val source: SourceInfoDto,
    @SerialName("hasUnexportedChanges") val hasUnexportedChanges: Boolean,
    @SerialName("current") val current: Int,
    @SerialName("layers") val layers: Map<String, LayerDto>,
    @SerialName("steps") val steps: List<StepDto>,
)

@Serializable
@SerialName("imageSize")
internal data class ImageSizeDto(
    @SerialName("width") val width: Int,
    @SerialName("height") val height: Int,
)

@Serializable
@SerialName("source")
internal data class SourceInfoDto(
    @SerialName("mimeType") val mimeType: String? = null,
    @SerialName("displayName") val displayName: String? = null,
    @SerialName("uri") val uri: String? = null,
    @SerialName("relativePath") val relativePath: String? = null,
)

@Serializable
@SerialName("step")
internal data class StepDto(
    @SerialName("label") val label: LabelDto,
    @SerialName("transform") val transform: TransformDto,
    @SerialName("nextLayerId") val nextLayerId: Long,
    @SerialName("nextStrokeNumber") val nextStrokeNumber: Int,
    @SerialName("nextRegionNumber") val nextRegionNumber: Int,
    @SerialName("layers") val layers: List<String>,
)

@Serializable
@SerialName("transform")
internal data class TransformDto(
    @SerialName("quarterTurns") val quarterTurns: Int = 0,
    @SerialName("flipHorizontal") val flipHorizontal: Boolean = false,
    @SerialName("flipVertical") val flipVertical: Boolean = false,
    @SerialName("straightenDegrees") val straightenDegrees: Float = 0f,
    @SerialName("crop") val crop: RectDto? = null,
    @SerialName("aspect") val aspect: AspectDto = AspectDto.Free,
)

@Serializable
@SerialName("rect")
internal data class RectDto(
    @SerialName("left") val left: Float,
    @SerialName("top") val top: Float,
    @SerialName("right") val right: Float,
    @SerialName("bottom") val bottom: Float,
)

@Serializable
@SerialName("aspect")
internal enum class AspectDto {
    @SerialName("free")
    Free,

    @SerialName("original")
    Original,

    @SerialName("square")
    Square,

    @SerialName("fourThree")
    FourThree,

    @SerialName("sixteenNine")
    SixteenNine,
}

/** The layer id lives in the key of [DraftFileDto.layers], not here. */
@Serializable
@SerialName("layer")
internal data class LayerDto(
    @SerialName("number") val number: Int,
    @SerialName("shape") val shape: ShapeDto,
    @SerialName("style") val style: StyleDto,
    @SerialName("name") val name: String? = null,
    @SerialName("hidden") val hidden: Boolean = false,
    @SerialName("locked") val locked: Boolean = false,
    @SerialName("previewOpacity") val previewOpacity: Float = 1f,
    @SerialName("inReview") val inReview: Boolean = false,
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

@Serializable
@SerialName("layerKind")
internal enum class LayerKindDto {
    @SerialName("stroke")
    Stroke,

    @SerialName("region")
    Region,
}

@Serializable
@SerialName("selectionShape")
internal enum class SelectionShapeDto {
    @SerialName("rectangle")
    Rectangle,

    @SerialName("ellipse")
    Ellipse,

    @SerialName("lasso")
    Lasso,

    @SerialName("polygon")
    Polygon,
}

@Serializable
@SerialName("styleKind")
internal enum class StyleKindDto {
    @SerialName("solid")
    Solid,

    @SerialName("blur")
    Blur,

    @SerialName("pixelate")
    Pixelate,

    @SerialName("smartFill")
    SmartFill,
}

@Serializable
@SerialName("layerRef")
internal data class LayerRefDto(
    @SerialName("kind") val kind: LayerKindDto,
    @SerialName("number") val number: Int,
    @SerialName("name") val name: String? = null,
)

@Serializable
@SerialName("label")
internal sealed interface LabelDto {
    @Serializable
    @SerialName("opened")
    data object Opened : LabelDto

    @Serializable
    @SerialName("addStroke")
    data class AddStroke(
        @SerialName("layer") val layer: LayerRefDto,
    ) : LabelDto

    @Serializable
    @SerialName("addRegion")
    data class AddRegion(
        @SerialName("layer") val layer: LayerRefDto,
        @SerialName("shape") val shape: SelectionShapeDto,
    ) : LabelDto

    @Serializable
    @SerialName("deleteLayers")
    data class DeleteLayers(
        @SerialName("layers") val layers: List<LayerRefDto>,
    ) : LabelDto

    @Serializable
    @SerialName("duplicate")
    data class Duplicate(
        @SerialName("source") val source: LayerRefDto,
        @SerialName("copy") val copy: LayerRefDto,
    ) : LabelDto

    @Serializable
    @SerialName("changeStyle")
    data class ChangeStyle(
        @SerialName("layer") val layer: LayerRefDto,
        @SerialName("from") val from: StyleKindDto,
        @SerialName("to") val to: StyleKindDto,
    ) : LabelDto

    @Serializable
    @SerialName("rename")
    data class Rename(
        @SerialName("layer") val layer: LayerRefDto,
        @SerialName("newName") val newName: String? = null,
    ) : LabelDto

    @Serializable
    @SerialName("setHidden")
    data class SetHidden(
        @SerialName("layer") val layer: LayerRefDto,
        @SerialName("hidden") val hidden: Boolean,
    ) : LabelDto

    @Serializable
    @SerialName("setLocked")
    data class SetLocked(
        @SerialName("layer") val layer: LayerRefDto,
        @SerialName("locked") val locked: Boolean,
    ) : LabelDto

    @Serializable
    @SerialName("reorder")
    data class Reorder(
        @SerialName("layer") val layer: LayerRefDto,
    ) : LabelDto

    @Serializable
    @SerialName("move")
    data class Move(
        @SerialName("layer") val layer: LayerRefDto,
    ) : LabelDto

    @Serializable
    @SerialName("resize")
    data class Resize(
        @SerialName("layer") val layer: LayerRefDto,
    ) : LabelDto

    @Serializable
    @SerialName("previewOpacity")
    data class PreviewOpacity(
        @SerialName("layer") val layer: LayerRefDto,
        @SerialName("opacity") val opacity: Float,
    ) : LabelDto

    @Serializable
    @SerialName("crop")
    data object Crop : LabelDto

    @Serializable
    @SerialName("applyTemplate")
    data class ApplyTemplate(
        @SerialName("templateName") val templateName: String,
        @SerialName("layerCount") val layerCount: Int,
    ) : LabelDto

    @Serializable
    @SerialName("reviewTemplateLayers")
    data class ReviewTemplateLayers(
        @SerialName("layerCount") val layerCount: Int,
    ) : LabelDto
}
