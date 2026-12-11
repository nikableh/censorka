package moe.nikableh.censorka.data.draft

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryStep

/** Thrown for a draft that cannot be stored or read as it stands. */
internal class DraftFormatException(
    message: String,
) : IllegalArgumentException(message)

/** Maps [Draft] to draft.json and back. Anything this build cannot read exactly counts as damaged. */
internal object DraftCodec {
    const val FORMAT_VERSION: Int = 1

    // No coerceInputValues, because an unknown style or label type from a newer build must fail, not turn into a default.
    private val json =
        Json {
            ignoreUnknownKeys = true
            classDiscriminator = "type"
            encodeDefaults = true
        }

    /**
     * Throws [DraftFormatException] for a draft the format cannot hold, such as a non-finite number or steps of
     * different image sizes.
     */
    fun encode(draft: Draft): String = json.encodeToString(DraftFileDto.serializer(), draft.toDto())

    /** Returns null when the text is not a draft this build can read in full. */
    fun decode(text: String): Draft? =
        try {
            val element = json.parseToJsonElement(text)
            val version = element.jsonObject["formatVersion"]?.jsonPrimitive?.intOrNull
            if (version != FORMAT_VERSION) {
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
        checkImageSize(imageSize)
        val keys = LayerKeys()
        val steps =
            history.steps.map { step ->
                val document = step.document
                if (document.imageSize != imageSize) throw DraftFormatException("Steps differ in image size")
                checkUniqueIds(document.layers)
                StepDto(
                    label = step.label.toDto(),
                    transform = document.transform.toDto(),
                    nextLayerId = document.nextLayerId,
                    nextStrokeNumber = document.nextStrokeNumber,
                    nextRegionNumber = document.nextRegionNumber,
                    layers = document.layers.map(keys::keyOf),
                )
            }
        return DraftFileDto(
            formatVersion = FORMAT_VERSION,
            imageSize = ImageSizeDto(imageSize.width, imageSize.height),
            source = SourceInfoDto(source.mimeType, source.displayName, source.uri, source.relativePath),
            hasUnexportedChanges = hasUnexportedChanges,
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
        val size = ImageSize(imageSize.width, imageSize.height)
        checkImageSize(size)
        val decoded = layers.mapValues { (key, layer) -> layer.toDomain(parseKey(key)) }
        val historySteps =
            steps.map { step ->
                val stepLayers = step.layers.map { key -> decoded[key] ?: throw DraftFormatException("No layer $key") }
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
                )
            }
        return Draft(
            source = SourceInfo(source.mimeType, source.displayName, source.uri, source.relativePath),
            history = History(historySteps, current),
            hasUnexportedChanges = hasUnexportedChanges,
        )
    }

    private fun parseKey(key: String): LayerId {
        val parts = key.split(':')
        val id = parts.getOrNull(0)?.toLongOrNull()
        val revision = parts.getOrNull(1)?.toIntOrNull()
        if (parts.size != 2 || id == null || revision == null || revision < 1) throw DraftFormatException("Bad layer key $key")
        return LayerId(id)
    }

    // Encode and decode run the same checks, so a draft that saves always reads back.
    private fun checkImageSize(size: ImageSize) {
        if (size.width <= 0 || size.height <= 0) throw DraftFormatException("Image size must be positive")
    }

    private fun checkUniqueIds(layers: List<Layer>) {
        if (layers.map { it.id }.toSet().size != layers.size) throw DraftFormatException("A step holds one layer id twice")
    }

    // The domain names a region by its first part, so a region without one cannot exist.
    private fun checkRegionStart(firstIsAdd: Boolean?) {
        if (firstIsAdd != true) throw DraftFormatException("A region starts with an added part")
    }

    private fun finite(value: Float): Float {
        if (!value.isFinite()) throw DraftFormatException("Number is not finite")
        return value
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

    private fun Point.toDto() = PointDto(finite(x), finite(y))

    private fun PointDto.toDomain() = Point(finite(x), finite(y))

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

    private fun LayerShape.toDto(): ShapeDto =
        when (this) {
            is LayerShape.Stroke -> {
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
                checkRegionStart(parts.firstOrNull()?.let { it.op == CombineOp.Add })
                ShapeDto.Region(parts.map { it.toDto() })
            }
        }

    private fun ShapeDto.toDomain(): LayerShape =
        when (this) {
            is ShapeDto.Stroke -> {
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
                checkRegionStart(parts.firstOrNull()?.let { it.op == CombineOpDto.Add })
                LayerShape.Region(parts.map { it.toDomain() })
            }
        }

    private fun RegionPart.toDto() =
        RegionPartDto(
            op =
                when (op) {
                    CombineOp.Add -> CombineOpDto.Add
                    CombineOp.Subtract -> CombineOpDto.Subtract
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

    private fun RegionPartDto.toDomain() =
        RegionPart(
            op =
                when (op) {
                    CombineOpDto.Add -> CombineOp.Add
                    CombineOpDto.Subtract -> CombineOp.Subtract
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

    private fun RedactionStyle.toDto(): StyleDto =
        when (this) {
            is RedactionStyle.Solid -> StyleDto.Solid(formatColor(rgb))
            is RedactionStyle.Blur -> StyleDto.Blur(finite(strength))
            is RedactionStyle.Pixelate -> StyleDto.Pixelate(finite(strength))
            RedactionStyle.SmartFill -> StyleDto.SmartFill
        }

    private fun StyleDto.toDomain(): RedactionStyle =
        when (this) {
            is StyleDto.Solid -> RedactionStyle.Solid(parseColor(color))
            is StyleDto.Blur -> RedactionStyle.Blur(finite(strength))
            is StyleDto.Pixelate -> RedactionStyle.Pixelate(finite(strength))
            StyleDto.SmartFill -> RedactionStyle.SmartFill
        }

    private fun formatColor(rgb: Int): String {
        if (rgb !in 0..0xFFFFFF) throw DraftFormatException("Colour is not opaque 0xRRGGBB")
        return "#" + rgb.toString(16).uppercase().padStart(6, '0')
    }

    private fun parseColor(text: String): Int {
        val digits = text.removePrefix("#")
        if (text.length != 7 || !text.startsWith('#') || !digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            throw DraftFormatException("Bad colour $text")
        }
        return digits.toInt(16)
    }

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
            is HistoryLabel.AddRegion -> LabelDto.AddRegion(layer.toDto(), shape.toDto())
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
        }

    private fun LabelDto.toDomain(): HistoryLabel =
        when (this) {
            LabelDto.Opened -> HistoryLabel.Opened
            is LabelDto.AddStroke -> HistoryLabel.AddStroke(layer.toDomain())
            is LabelDto.AddRegion -> HistoryLabel.AddRegion(layer.toDomain(), shape.toDomain())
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
        }
}
