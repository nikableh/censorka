package moe.nikableh.censorka.data.draft

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import moe.nikableh.censorka.data.format.CombineOpDto
import moe.nikableh.censorka.data.format.ImageSizeDto
import moe.nikableh.censorka.data.format.RegionPartDto
import moe.nikableh.censorka.data.format.ShapeDto
import moe.nikableh.censorka.data.format.StyleDto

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
    // Version 1 has no such key and reads as false
    @SerialName("templateOfferClosed") val templateOfferClosed: Boolean = false,
    // Versions 1 and 2 have no such key and follow Settings
    @SerialName("export") val export: ExportChoicesDto = ExportChoicesDto(),
    @SerialName("current") val current: Int,
    @SerialName("layers") val layers: Map<String, LayerDto>,
    @SerialName("steps") val steps: List<StepDto>,
)

/** Version 6 dropped the original's name, URI, folder and volume. */
@Serializable
@SerialName("source")
internal data class SourceInfoDto(
    @SerialName("mimeType") val mimeType: String? = null,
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
    // Versions 1 to 7 have no such key and read with no live selection
    @SerialName("selection") val selection: List<RegionPartDto> = emptyList(),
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
        @SerialName("square") val square: Boolean = false,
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

    @Serializable
    @SerialName("showHiddenLayers")
    data class ShowHiddenLayers(
        @SerialName("layerCount") val layerCount: Int,
    ) : LabelDto

    @Serializable
    @SerialName("select")
    data class Select(
        @SerialName("shape") val shape: SelectionShapeDto,
        @SerialName("square") val square: Boolean = false,
        @SerialName("op") val op: CombineOpDto? = null,
    ) : LabelDto

    @Serializable
    @SerialName("moveSelection")
    data object MoveSelection : LabelDto

    @Serializable
    @SerialName("resizeSelection")
    data object ResizeSelection : LabelDto

    @Serializable
    @SerialName("deselect")
    data object Deselect : LabelDto
}

/** Null follows Settings. Added in version 3. Version 6 dropped saveTarget. */
@Serializable
@SerialName("export")
internal data class ExportChoicesDto(
    @SerialName("format") val format: ExportFormatDto? = null,
    @SerialName("quality") val quality: Int? = null,
)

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
