package moe.nikableh.censorka.data.draft

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import moe.nikableh.censorka.data.format.ImageSizeDto
import moe.nikableh.censorka.data.format.PointDto
import moe.nikableh.censorka.data.format.ShapeDto
import moe.nikableh.censorka.data.format.StrokePathDto

/**
 * The draft.json format. These classes are the file and nothing else. A Kotlin rename must never change the format, so
 * every class, subtype and enum constant carries its own serial name.
 *
 * Files of released versions stay readable, so a field added since has a default that means what its absence did.
 *
 * Each layer revision is stored once in [layers], keyed "id:revision". A step lists the keys of its layers bottom first.
 * Each stroke path is stored once in [paths], since every stroke added to a layer makes a revision that repeats the
 * paths before it.
 */
@Serializable
@SerialName("draft")
internal data class DraftFileDto(
    @SerialName("formatVersion") val formatVersion: Int,
    @SerialName("photoSize") val photoSize: ImageSizeDto,
    @SerialName("source") val source: SourceInfoDto,
    @SerialName("export") val export: ExportChoicesDto = ExportChoicesDto(),
    @SerialName("current") val current: Int,
    @SerialName("paths") val paths: Map<String, StrokePathDto> = emptyMap(),
    @SerialName("layers") val layers: Map<String, LayerDto>,
    @SerialName("steps") val steps: List<StepDto>,
)

@Serializable
@SerialName("source")
internal data class SourceInfoDto(
    @SerialName("mimeType") val mimeType: String? = null,
    /** Added in version 25. */
    @SerialName("takenHere") val takenHere: Boolean = false,
)

@Serializable
@SerialName("step")
internal data class StepDto(
    @SerialName("label") val label: LabelDto,
    /** Clockwise from the top left, in photo pixels. Null keeps the photo as it is. Added in version 25. */
    @SerialName("corners") val corners: List<PointDto>? = null,
    @SerialName("transform") val transform: TransformDto,
    @SerialName("nextLayerId") val nextLayerId: Long,
    @SerialName("nextStrokeNumber") val nextStrokeNumber: Int,
    @SerialName("nextRegionNumber") val nextRegionNumber: Int,
    /** Added in version 27. */
    @SerialName("nextImageNumber") val nextImageNumber: Int = 1,
    /** Added in version 30. */
    @SerialName("nextTextNumber") val nextTextNumber: Int = 1,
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
    @SerialName("name") val name: String? = null,
    @SerialName("hidden") val hidden: Boolean = false,
    @SerialName("locked") val locked: Boolean = false,
    @SerialName("previewOpacity") val previewOpacity: Float = 1f,
)

@Serializable
@SerialName("layerKind")
internal enum class LayerKindDto {
    @SerialName("stroke")
    Stroke,

    @SerialName("region")
    Region,

    /** Added in version 27. */
    @SerialName("image")
    Image,

    /** Added in version 30. */
    @SerialName("text")
    Text,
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
    @SerialName("addToStroke")
    data class AddToStroke(
        @SerialName("layer") val layer: LayerRefDto,
    ) : LabelDto

    @Serializable
    @SerialName("erase")
    data class Erase(
        @SerialName("layer") val layer: LayerRefDto,
    ) : LabelDto

    @Serializable
    @SerialName("addRegion")
    data class AddRegion(
        @SerialName("layer") val layer: LayerRefDto,
        @SerialName("shape") val shape: SelectionShapeDto,
        @SerialName("square") val square: Boolean = false,
    ) : LabelDto

    /** Added in version 27. */
    @Serializable
    @SerialName("addImage")
    data class AddImage(
        @SerialName("layer") val layer: LayerRefDto,
    ) : LabelDto

    /** Added in version 30. */
    @Serializable
    @SerialName("addText")
    data class AddText(
        @SerialName("layer") val layer: LayerRefDto,
    ) : LabelDto

    /** Added in version 30. */
    @Serializable
    @SerialName("editText")
    data class EditText(
        @SerialName("layer") val layer: LayerRefDto,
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

    /** Added in version 19. */
    @Serializable
    @SerialName("mergeDown")
    data class MergeDown(
        @SerialName("upper") val upper: LayerRefDto,
        @SerialName("layer") val layer: LayerRefDto,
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
        @SerialName("layers") val layers: List<LayerRefDto>,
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
        @SerialName("layers") val layers: List<LayerRefDto>,
    ) : LabelDto

    @Serializable
    @SerialName("resize")
    data class Resize(
        @SerialName("layer") val layer: LayerRefDto,
    ) : LabelDto

    @Serializable
    @SerialName("rotate")
    data class Rotate(
        @SerialName("layer") val layer: LayerRefDto,
        /** Added in version 26. The layer's shape has its angle either way, so 0 only leaves the turn out of the transform menu. */
        @SerialName("degrees") val degrees: Float = 0f,
    ) : LabelDto

    /** Added in version 26. */
    @Serializable
    @SerialName("transform")
    data class Transform(
        @SerialName("layer") val layer: LayerRefDto,
        @SerialName("degrees") val degrees: Float,
    ) : LabelDto

    /** Added in version 16. */
    @Serializable
    @SerialName("reshape")
    data class Reshape(
        @SerialName("layer") val layer: LayerRefDto,
    ) : LabelDto

    /** Added in version 27. */
    @Serializable
    @SerialName("changeStyle")
    data class ChangeStyle(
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
    @SerialName("showHiddenLayers")
    data class ShowHiddenLayers(
        @SerialName("layerCount") val layerCount: Int,
    ) : LabelDto
}

/** Null follows Settings. [keepMetadata] was added in version 31, [resize] and [maxKilobytes] in version 33. */
@Serializable
@SerialName("export")
internal data class ExportChoicesDto(
    @SerialName("format") val format: ExportFormatDto? = null,
    @SerialName("quality") val quality: Int? = null,
    @SerialName("keepMetadata") val keepMetadata: Boolean = false,
    @SerialName("resize") val resize: ResizeDto? = null,
    @SerialName("maxKilobytes") val maxKilobytes: Int? = null,
)

@Serializable
@SerialName("resize")
internal sealed interface ResizeDto {
    @Serializable
    @SerialName("percent")
    data class Percent(
        @SerialName("percent") val percent: Int,
    ) : ResizeDto

    @Serializable
    @SerialName("width")
    data class Width(
        @SerialName("pixels") val pixels: Int,
    ) : ResizeDto

    @Serializable
    @SerialName("height")
    data class Height(
        @SerialName("pixels") val pixels: Int,
    ) : ResizeDto

    @Serializable
    @SerialName("exact")
    data class Exact(
        @SerialName("size") val size: ImageSizeDto,
    ) : ResizeDto
}

@Serializable
@SerialName("exportFormat")
internal enum class ExportFormatDto {
    @SerialName("png")
    Png,

    @SerialName("jpeg")
    Jpeg,

    @SerialName("webp")
    Webp,
}
