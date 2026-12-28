package moe.nikableh.censorka.data.draft

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.nikableh.censorka.data.format.FormatException
import moe.nikableh.censorka.data.format.PointDto
import moe.nikableh.censorka.data.format.StrokePathDto
import moe.nikableh.censorka.data.format.finite
import moe.nikableh.censorka.data.format.toDomain
import moe.nikableh.censorka.data.format.toDto
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.ExportQuality
import moe.nikableh.censorka.domain.export.FileLimit
import moe.nikableh.censorka.domain.export.Resize
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryStep

/**
 * Maps [Draft] to draft.json and back. Reads every version from [OLDEST_VERSION] on, since an update must not cost anyone a
 * draft. Anything else this build cannot read exactly counts as damaged.
 */
internal object DraftCodec {
    const val FORMAT_VERSION: Int = 33

    /** What version 1.0.0 of the app writes. It never goes up. */
    const val OLDEST_VERSION: Int = 25

    // No coerceInputValues, because an unknown style or label type from a newer build must fail, not turn into a default.
    private val json =
        Json {
            ignoreUnknownKeys = true
            classDiscriminator = "type"
            encodeDefaults = true
        }

    /**
     * Throws [FormatException] for a draft the format cannot hold, such as a non-finite number or steps of
     * different photo sizes.
     */
    fun encode(draft: Draft): String = json.encodeToString(DraftFileDto.serializer(), draft.toDto())

    /** Returns null when the text is not a draft this build can read in full. */
    fun decode(text: String): Draft? =
        try {
            val element = json.parseToJsonElement(text)
            val version = element.jsonObject["formatVersion"]?.jsonPrimitive?.intOrNull
            if (version !in OLDEST_VERSION..FORMAT_VERSION) {
                null
            } else {
                json.decodeFromJsonElement(DraftFileDto.serializer(), element).toDomain()
            }
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

    private fun Draft.toDto(): DraftFileDto {
        val photoSize =
            history.steps
                .first()
                .document.photoSize
        val photoSizeDto = photoSize.toDto()
        val paths = PathKeys()
        val keys = LayerKeys(paths)
        val steps =
            history.steps.map { step ->
                val document = step.document
                if (document.photoSize != photoSize) throw FormatException("Steps differ in photo size")
                checkUniqueIds(document.layers)
                StepDto(
                    label = step.label.toDto(),
                    corners = document.corners?.toDto(photoSize),
                    transform = document.transform.toDto(),
                    nextLayerId = document.nextLayerId,
                    nextStrokeNumber = document.nextStrokeNumber,
                    nextRegionNumber = document.nextRegionNumber,
                    nextImageNumber = document.nextImageNumber,
                    nextTextNumber = document.nextTextNumber,
                    layers = document.layers.map(keys::keyOf),
                )
            }
        return DraftFileDto(
            formatVersion = FORMAT_VERSION,
            photoSize = photoSizeDto,
            source = SourceInfoDto(source.mimeType, source.takenHere),
            export = export.toDto(),
            current = history.current,
            paths = paths.paths,
            layers = keys.layers,
            steps = steps,
        )
    }

    /** Gives each distinct path the next number as its key. */
    private class PathKeys {
        private val keyByPath = HashMap<StrokePath, String>()
        val paths = LinkedHashMap<String, StrokePathDto>()

        fun keyOf(path: StrokePath): String =
            keyByPath.getOrPut(path) {
                val dto = path.toDto()
                val key = (paths.size + 1).toString()
                paths[key] = dto
                key
            }
    }

    /** Gives each distinct content of a layer id the next revision, so one key never names two contents. */
    private class LayerKeys(
        private val paths: PathKeys,
    ) {
        private val keyByContent = HashMap<Layer, String>()
        private val revisionsById = HashMap<Long, Int>()
        val layers = LinkedHashMap<String, LayerDto>()

        fun keyOf(layer: Layer): String =
            keyByContent.getOrPut(layer) {
                val revision = (revisionsById[layer.id.value] ?: 0) + 1
                revisionsById[layer.id.value] = revision
                val key = "${layer.id.value}:$revision"
                layers[key] = layer.toDto(paths::keyOf)
                key
            }
    }

    private fun DraftFileDto.toDomain(): Draft {
        val size = photoSize.toDomain()
        val decodedPaths =
            paths.mapValues { (_, path) -> path.toDomain() }
        val pathOf = { key: String -> decodedPaths[key] ?: throw FormatException("No path $key") }
        val decoded = layers.mapValues { (key, layer) -> layer.toDomain(parseKey(key), pathOf) }
        val historySteps =
            steps.map { step ->
                val stepLayers = step.layers.map { key -> decoded[key] ?: throw FormatException("No layer $key") }
                checkUniqueIds(stepLayers)
                HistoryStep(
                    label = step.label.toDomain(),
                    document =
                        Document(
                            photoSize = size,
                            transform = step.transform.toDomain(),
                            layers = stepLayers,
                            nextLayerId = step.nextLayerId,
                            nextStrokeNumber = step.nextStrokeNumber,
                            nextRegionNumber = step.nextRegionNumber,
                            nextImageNumber = step.nextImageNumber,
                            nextTextNumber = step.nextTextNumber,
                            corners = step.corners?.toCorners(size),
                        ),
                )
            }
        return Draft(
            source = SourceInfo(source.mimeType, source.takenHere),
            history = History(historySteps, current),
            export = export.toDomain(),
        )
    }

    private fun parseKey(key: String): LayerId {
        val parts = key.split(':')
        val id = parts.getOrNull(0)?.toLongOrNull()
        val revision = parts.getOrNull(1)?.toIntOrNull()
        if (parts.size != 2 || id == null || revision == null || revision < 1) throw FormatException("Bad layer key $key")
        return LayerId(id)
    }

    private fun checkUniqueIds(layers: List<Layer>) {
        if (layers.map { it.id }.toSet().size != layers.size) throw FormatException("A step holds one layer id twice")
    }

    private fun Layer.toDto(pathKey: (StrokePath) -> String) =
        LayerDto(
            number = number,
            shape = shape.toDto(pathKey),
            name = name,
            hidden = hidden,
            locked = locked,
            previewOpacity = finite(previewOpacity),
        )

    private fun LayerDto.toDomain(
        id: LayerId,
        pathOf: (String) -> StrokePath,
    ) = Layer(
        id = id,
        number = number,
        shape = shape.toDomain(pathOf),
        name = name,
        hidden = hidden,
        locked = locked,
        previewOpacity = finite(previewOpacity),
    )

    private fun PageCorners.toDto(photoSize: ImageSize): List<PointDto> = checkedFor(photoSize).points.map { PointDto(it.x, it.y) }

    private fun List<PointDto>.toCorners(photoSize: ImageSize): PageCorners {
        if (size != 4) throw FormatException("A page has 4 corners, found $size")
        val (a, b, c, d) = map { Point(it.x, it.y) }
        return PageCorners(a, b, c, d).checkedFor(photoSize)
    }

    private fun PageCorners.checkedFor(photoSize: ImageSize): PageCorners =
        if (fits(photoSize)) this else throw FormatException("Corners do not make a page in the photo")

    private fun Rect.toDto() = RectDto(finite(left), finite(top), finite(right), finite(bottom))

    private fun RectDto.toDomain() = Rect(finite(left), finite(top), finite(right), finite(bottom))

    private fun ImageTransform.toDto() =
        TransformDto(
            quarterTurns = quarterTurns,
            flipHorizontal = flipHorizontal,
            flipVertical = flipVertical,
            straightenDegrees = finite(straightenDegrees),
            crop = crop?.toDto(),
            aspect =
                when (aspect) {
                    AspectPreset.Free -> AspectDto.Free
                    AspectPreset.Original -> AspectDto.Original
                    AspectPreset.Square -> AspectDto.Square
                    AspectPreset.FourThree -> AspectDto.FourThree
                    AspectPreset.SixteenNine -> AspectDto.SixteenNine
                },
        )

    private fun TransformDto.toDomain() =
        ImageTransform(
            quarterTurns = quarterTurns,
            flipHorizontal = flipHorizontal,
            flipVertical = flipVertical,
            straightenDegrees = finite(straightenDegrees),
            crop = crop?.toDomain(),
            aspect =
                when (aspect) {
                    AspectDto.Free -> AspectPreset.Free
                    AspectDto.Original -> AspectPreset.Original
                    AspectDto.Square -> AspectPreset.Square
                    AspectDto.FourThree -> AspectPreset.FourThree
                    AspectDto.SixteenNine -> AspectPreset.SixteenNine
                },
        )

    private fun LayerRef.toDto() =
        LayerRefDto(
            kind =
                when (kind) {
                    LayerKind.Stroke -> LayerKindDto.Stroke
                    LayerKind.Region -> LayerKindDto.Region
                    LayerKind.Image -> LayerKindDto.Image
                    LayerKind.Text -> LayerKindDto.Text
                },
            number = number,
            name = name,
        )

    private fun LayerRefDto.toDomain() =
        LayerRef(
            kind =
                when (kind) {
                    LayerKindDto.Stroke -> LayerKind.Stroke
                    LayerKindDto.Region -> LayerKind.Region
                    LayerKindDto.Image -> LayerKind.Image
                    LayerKindDto.Text -> LayerKind.Text
                },
            number = number,
            name = name,
        )

    private fun SelectionShape.toDto() =
        when (this) {
            SelectionShape.Rectangle -> SelectionShapeDto.Rectangle
            SelectionShape.Ellipse -> SelectionShapeDto.Ellipse
            SelectionShape.Lasso -> SelectionShapeDto.Lasso
            SelectionShape.Polygon -> SelectionShapeDto.Polygon
        }

    private fun SelectionShapeDto.toDomain() =
        when (this) {
            SelectionShapeDto.Rectangle -> SelectionShape.Rectangle
            SelectionShapeDto.Ellipse -> SelectionShape.Ellipse
            SelectionShapeDto.Lasso -> SelectionShape.Lasso
            SelectionShapeDto.Polygon -> SelectionShape.Polygon
        }

    private fun HistoryLabel.toDto(): LabelDto =
        when (this) {
            HistoryLabel.Opened -> LabelDto.Opened
            is HistoryLabel.AddStroke -> LabelDto.AddStroke(layer.toDto())
            is HistoryLabel.AddToStroke -> LabelDto.AddToStroke(layer.toDto())
            is HistoryLabel.Erase -> LabelDto.Erase(layer.toDto())
            is HistoryLabel.AddRegion -> LabelDto.AddRegion(layer.toDto(), shape.toDto(), square)
            is HistoryLabel.AddImage -> LabelDto.AddImage(layer.toDto())
            is HistoryLabel.AddText -> LabelDto.AddText(layer.toDto())
            is HistoryLabel.EditText -> LabelDto.EditText(layer.toDto())
            is HistoryLabel.DeleteLayers -> LabelDto.DeleteLayers(layers.map { it.toDto() })
            is HistoryLabel.Duplicate -> LabelDto.Duplicate(source.toDto(), copy.toDto())
            is HistoryLabel.MergeDown -> LabelDto.MergeDown(upper.toDto(), layer.toDto())
            is HistoryLabel.Rename -> LabelDto.Rename(layer.toDto(), newName)
            is HistoryLabel.SetHidden -> LabelDto.SetHidden(layers.map { it.toDto() }, hidden)
            is HistoryLabel.SetLocked -> LabelDto.SetLocked(layer.toDto(), locked)
            is HistoryLabel.Reorder -> LabelDto.Reorder(layer.toDto())
            is HistoryLabel.Move -> LabelDto.Move(layers.map { it.toDto() })
            is HistoryLabel.Resize -> LabelDto.Resize(layer.toDto())
            is HistoryLabel.Rotate -> LabelDto.Rotate(layer.toDto(), finite(degrees))
            is HistoryLabel.Transform -> LabelDto.Transform(layer.toDto(), finite(degrees))
            is HistoryLabel.Reshape -> LabelDto.Reshape(layer.toDto())
            is HistoryLabel.ChangeStyle -> LabelDto.ChangeStyle(layer.toDto())
            is HistoryLabel.PreviewOpacity -> LabelDto.PreviewOpacity(layer.toDto(), finite(opacity))
            HistoryLabel.Crop -> LabelDto.Crop
            is HistoryLabel.ShowHiddenLayers -> LabelDto.ShowHiddenLayers(layerCount)
        }

    private fun LabelDto.toDomain(): HistoryLabel =
        when (this) {
            LabelDto.Opened -> HistoryLabel.Opened
            is LabelDto.AddStroke -> HistoryLabel.AddStroke(layer.toDomain())
            is LabelDto.AddToStroke -> HistoryLabel.AddToStroke(layer.toDomain())
            is LabelDto.Erase -> HistoryLabel.Erase(layer.toDomain())
            is LabelDto.AddRegion -> HistoryLabel.AddRegion(layer.toDomain(), shape.toDomain(), square)
            is LabelDto.AddImage -> HistoryLabel.AddImage(layer.toDomain())
            is LabelDto.AddText -> HistoryLabel.AddText(layer.toDomain())
            is LabelDto.EditText -> HistoryLabel.EditText(layer.toDomain())
            is LabelDto.DeleteLayers -> HistoryLabel.DeleteLayers(layers.map { it.toDomain() })
            is LabelDto.Duplicate -> HistoryLabel.Duplicate(source.toDomain(), copy.toDomain())
            is LabelDto.MergeDown -> HistoryLabel.MergeDown(upper.toDomain(), layer.toDomain())
            is LabelDto.Rename -> HistoryLabel.Rename(layer.toDomain(), newName)
            is LabelDto.SetHidden -> HistoryLabel.SetHidden(layers.map { it.toDomain() }, hidden)
            is LabelDto.SetLocked -> HistoryLabel.SetLocked(layer.toDomain(), locked)
            is LabelDto.Reorder -> HistoryLabel.Reorder(layer.toDomain())
            is LabelDto.Move -> HistoryLabel.Move(layers.map { it.toDomain() })
            is LabelDto.Resize -> HistoryLabel.Resize(layer.toDomain())
            is LabelDto.Rotate -> HistoryLabel.Rotate(layer.toDomain(), finite(degrees))
            is LabelDto.Transform -> HistoryLabel.Transform(layer.toDomain(), finite(degrees))
            is LabelDto.Reshape -> HistoryLabel.Reshape(layer.toDomain())
            is LabelDto.ChangeStyle -> HistoryLabel.ChangeStyle(layer.toDomain())
            is LabelDto.PreviewOpacity -> HistoryLabel.PreviewOpacity(layer.toDomain(), finite(opacity))
            LabelDto.Crop -> HistoryLabel.Crop
            is LabelDto.ShowHiddenLayers -> HistoryLabel.ShowHiddenLayers(layerCount)
        }

    private fun ExportChoices.toDto() =
        ExportChoicesDto(
            format =
                when (format) {
                    null -> null
                    ExportFormat.Png -> ExportFormatDto.Png
                    ExportFormat.Jpeg -> ExportFormatDto.Jpeg
                    ExportFormat.Webp -> ExportFormatDto.Webp
                },
            quality = quality?.let(ExportQuality::coerce),
            keepMetadata = keepMetadata,
            resize =
                when (val resize = resize) {
                    null -> null
                    is Resize.Percent -> ResizeDto.Percent(resize.percent)
                    is Resize.Side -> if (resize.side == SizeSide.Width) ResizeDto.Width(resize.pixels) else ResizeDto.Height(resize.pixels)
                    is Resize.Exact -> ResizeDto.Exact(resize.size.toDto())
                },
            maxKilobytes = maxKilobytes?.let(FileLimit::coerce),
        )

    // A number out of range is clamped rather than counted as damage, since it changes no redaction
    private fun ExportChoicesDto.toDomain() =
        ExportChoices(
            format =
                when (format) {
                    null -> null
                    ExportFormatDto.Png -> ExportFormat.Png
                    ExportFormatDto.Jpeg -> ExportFormat.Jpeg
                    ExportFormatDto.Webp -> ExportFormat.Webp
                },
            quality = quality?.let(ExportQuality::coerce),
            keepMetadata = keepMetadata,
            resize =
                when (val resize = resize) {
                    null -> null
                    is ResizeDto.Percent -> Resize.Percent(resize.percent.coerceAtLeast(1))
                    is ResizeDto.Width -> Resize.Side(SizeSide.Width, resize.pixels.coerceAtLeast(1))
                    is ResizeDto.Height -> Resize.Side(SizeSide.Height, resize.pixels.coerceAtLeast(1))
                    is ResizeDto.Exact -> Resize.Exact(ImageSize(resize.size.width.coerceAtLeast(1), resize.size.height.coerceAtLeast(1)))
                },
            maxKilobytes = maxKilobytes?.let(FileLimit::coerce),
        )
}
