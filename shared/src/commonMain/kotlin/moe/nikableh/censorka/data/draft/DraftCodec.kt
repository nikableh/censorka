package moe.nikableh.censorka.data.draft

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.nikableh.censorka.data.format.FormatException
import moe.nikableh.censorka.data.format.finite
import moe.nikableh.censorka.data.format.toDomain
import moe.nikableh.censorka.data.format.toDto
import moe.nikableh.censorka.data.format.toSelection
import moe.nikableh.censorka.data.format.toSelectionDto
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.ExportQuality
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryStep

/**
 * Maps [Draft] to draft.json and back. Anything this build cannot read exactly counts as damaged, and an older
 * version reads with defaults for what it lacks.
 */
internal object DraftCodec {
    const val FORMAT_VERSION: Int = 8

    // No coerceInputValues, because an unknown style or label type from a newer build must fail, not turn into a default.
    private val json =
        Json {
            ignoreUnknownKeys = true
            classDiscriminator = "type"
            encodeDefaults = true
        }

    /**
     * Throws [FormatException] for a draft the format cannot hold, such as a non-finite number or steps of
     * different image sizes.
     */
    fun encode(draft: Draft): String = json.encodeToString(DraftFileDto.serializer(), draft.toDto())

    /** Returns null when the text is not a draft this build can read in full. */
    fun decode(text: String): Draft? =
        try {
            val element = json.parseToJsonElement(text)
            val version = element.jsonObject["formatVersion"]?.jsonPrimitive?.intOrNull
            if (version == null || version !in 1..FORMAT_VERSION) {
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
        val imageSize =
            history.steps
                .first()
                .document.imageSize
        val imageSizeDto = imageSize.toDto()
        val keys = LayerKeys()
        val steps =
            history.steps.map { step ->
                val document = step.document
                if (document.imageSize != imageSize) throw FormatException("Steps differ in image size")
                checkUniqueIds(document.layers)
                StepDto(
                    label = step.label.toDto(),
                    transform = document.transform.toDto(),
                    nextLayerId = document.nextLayerId,
                    nextStrokeNumber = document.nextStrokeNumber,
                    nextRegionNumber = document.nextRegionNumber,
                    layers = document.layers.map(keys::keyOf),
                    selection = step.selection.toSelectionDto(),
                )
            }
        return DraftFileDto(
            formatVersion = FORMAT_VERSION,
            imageSize = imageSizeDto,
            source = SourceInfoDto(source.mimeType),
            hasUnexportedChanges = hasUnexportedChanges,
            templateOfferClosed = templateOfferClosed,
            export = export.toDto(),
            current = history.current,
            layers = keys.layers,
            steps = steps,
        )
    }

    /** Gives each distinct content of a layer id the next revision, so one key never names two contents. */
    private class LayerKeys {
        private val keyByContent = HashMap<Layer, String>()
        private val revisionsById = HashMap<Long, Int>()
        val layers = LinkedHashMap<String, LayerDto>()

        fun keyOf(layer: Layer): String =
            keyByContent.getOrPut(layer) {
                val revision = (revisionsById[layer.id.value] ?: 0) + 1
                revisionsById[layer.id.value] = revision
                val key = "${layer.id.value}:$revision"
                layers[key] = layer.toDto()
                key
            }
    }

    private fun DraftFileDto.toDomain(): Draft {
        val size = imageSize.toDomain()
        val decoded = layers.mapValues { (key, layer) -> layer.toDomain(parseKey(key)) }
        val historySteps =
            steps.map { step ->
                val stepLayers = step.layers.map { key -> decoded[key] ?: throw FormatException("No layer $key") }
                checkUniqueIds(stepLayers)
                HistoryStep(
                    label = step.label.toDomain(),
                    document =
                        Document(
                            imageSize = size,
                            transform = step.transform.toDomain(),
                            layers = stepLayers,
                            nextLayerId = step.nextLayerId,
                            nextStrokeNumber = step.nextStrokeNumber,
                            nextRegionNumber = step.nextRegionNumber,
                        ),
                    selection = step.selection.toSelection(),
                )
            }
        return Draft(
            source = SourceInfo(source.mimeType),
            history = History(historySteps, current),
            hasUnexportedChanges = hasUnexportedChanges,
            templateOfferClosed = templateOfferClosed,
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

    private fun Layer.toDto() =
        LayerDto(
            number = number,
            shape = shape.toDto(),
            style = style.toDto(),
            name = name,
            hidden = hidden,
            locked = locked,
            previewOpacity = finite(previewOpacity),
            inReview = inReview,
        )

    private fun LayerDto.toDomain(id: LayerId) =
        Layer(
            id = id,
            number = number,
            shape = shape.toDomain(),
            style = style.toDomain(),
            name = name,
            hidden = hidden,
            locked = locked,
            previewOpacity = finite(previewOpacity),
            inReview = inReview,
        )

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

    private fun StyleKind.toDto() =
        when (this) {
            StyleKind.Solid -> StyleKindDto.Solid
            StyleKind.Blur -> StyleKindDto.Blur
            StyleKind.Pixelate -> StyleKindDto.Pixelate
            StyleKind.SmartFill -> StyleKindDto.SmartFill
        }

    private fun StyleKindDto.toDomain() =
        when (this) {
            StyleKindDto.Solid -> StyleKind.Solid
            StyleKindDto.Blur -> StyleKind.Blur
            StyleKindDto.Pixelate -> StyleKind.Pixelate
            StyleKindDto.SmartFill -> StyleKind.SmartFill
        }

    private fun HistoryLabel.toDto(): LabelDto =
        when (this) {
            HistoryLabel.Opened -> LabelDto.Opened
            is HistoryLabel.AddStroke -> LabelDto.AddStroke(layer.toDto())
            is HistoryLabel.AddRegion -> LabelDto.AddRegion(layer.toDto(), shape.toDto(), square)
            is HistoryLabel.DeleteLayers -> LabelDto.DeleteLayers(layers.map { it.toDto() })
            is HistoryLabel.Duplicate -> LabelDto.Duplicate(source.toDto(), copy.toDto())
            is HistoryLabel.ChangeStyle -> LabelDto.ChangeStyle(layer.toDto(), from.toDto(), to.toDto())
            is HistoryLabel.Rename -> LabelDto.Rename(layer.toDto(), newName)
            is HistoryLabel.SetHidden -> LabelDto.SetHidden(layer.toDto(), hidden)
            is HistoryLabel.SetLocked -> LabelDto.SetLocked(layer.toDto(), locked)
            is HistoryLabel.Reorder -> LabelDto.Reorder(layer.toDto())
            is HistoryLabel.Move -> LabelDto.Move(layer.toDto())
            is HistoryLabel.Resize -> LabelDto.Resize(layer.toDto())
            is HistoryLabel.PreviewOpacity -> LabelDto.PreviewOpacity(layer.toDto(), finite(opacity))
            HistoryLabel.Crop -> LabelDto.Crop
            is HistoryLabel.ApplyTemplate -> LabelDto.ApplyTemplate(templateName, layerCount)
            is HistoryLabel.ReviewTemplateLayers -> LabelDto.ReviewTemplateLayers(layerCount)
            is HistoryLabel.ShowHiddenLayers -> LabelDto.ShowHiddenLayers(layerCount)
            is HistoryLabel.Select -> LabelDto.Select(shape.toDto(), square, op?.toDto())
            HistoryLabel.MoveSelection -> LabelDto.MoveSelection
            HistoryLabel.ResizeSelection -> LabelDto.ResizeSelection
            HistoryLabel.Deselect -> LabelDto.Deselect
        }

    private fun LabelDto.toDomain(): HistoryLabel =
        when (this) {
            LabelDto.Opened -> HistoryLabel.Opened
            is LabelDto.AddStroke -> HistoryLabel.AddStroke(layer.toDomain())
            is LabelDto.AddRegion -> HistoryLabel.AddRegion(layer.toDomain(), shape.toDomain(), square)
            is LabelDto.DeleteLayers -> HistoryLabel.DeleteLayers(layers.map { it.toDomain() })
            is LabelDto.Duplicate -> HistoryLabel.Duplicate(source.toDomain(), copy.toDomain())
            is LabelDto.ChangeStyle -> HistoryLabel.ChangeStyle(layer.toDomain(), from.toDomain(), to.toDomain())
            is LabelDto.Rename -> HistoryLabel.Rename(layer.toDomain(), newName)
            is LabelDto.SetHidden -> HistoryLabel.SetHidden(layer.toDomain(), hidden)
            is LabelDto.SetLocked -> HistoryLabel.SetLocked(layer.toDomain(), locked)
            is LabelDto.Reorder -> HistoryLabel.Reorder(layer.toDomain())
            is LabelDto.Move -> HistoryLabel.Move(layer.toDomain())
            is LabelDto.Resize -> HistoryLabel.Resize(layer.toDomain())
            is LabelDto.PreviewOpacity -> HistoryLabel.PreviewOpacity(layer.toDomain(), finite(opacity))
            LabelDto.Crop -> HistoryLabel.Crop
            is LabelDto.ApplyTemplate -> HistoryLabel.ApplyTemplate(templateName, layerCount)
            is LabelDto.ReviewTemplateLayers -> HistoryLabel.ReviewTemplateLayers(layerCount)
            is LabelDto.ShowHiddenLayers -> HistoryLabel.ShowHiddenLayers(layerCount)
            is LabelDto.Select -> HistoryLabel.Select(shape.toDomain(), square, op?.toDomain())
            LabelDto.MoveSelection -> HistoryLabel.MoveSelection
            LabelDto.ResizeSelection -> HistoryLabel.ResizeSelection
            LabelDto.Deselect -> HistoryLabel.Deselect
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
        )

    // A quality out of range is clamped rather than counted as damage, since it changes no redaction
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
        )
}
