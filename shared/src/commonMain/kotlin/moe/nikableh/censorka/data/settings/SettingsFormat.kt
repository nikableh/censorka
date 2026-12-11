package moe.nikableh.censorka.data.settings

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import moe.nikableh.censorka.data.format.CapsDto
import moe.nikableh.censorka.data.format.StyleDto
import moe.nikableh.censorka.data.format.TipDto
import moe.nikableh.censorka.data.format.formatColor
import moe.nikableh.censorka.data.format.parseColor
import moe.nikableh.censorka.data.format.toDomain
import moe.nikableh.censorka.data.format.toDto
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RecentColours
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.settings.DefaultFormat
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.domain.settings.ThemeMode

/*
 * settings.json. Version 2 added defaultStyle, defaultBrush and recentColors, written the way draft.json and
 * templates.json write styles and colours. Each of them reads on its own and falls back to its default, so one value
 * this build cannot read never resets the rest of the file.
 */

@Serializable
internal data class SettingsDto(
    @SerialName("formatVersion") val formatVersion: Int = Settings.FORMAT_VERSION,
    @SerialName("themeMode") val themeMode: ThemeMode = ThemeMode.System,
    @SerialName("saveTarget") val saveTarget: SaveTarget = SaveTarget.Album,
    @SerialName("defaultFormat") val defaultFormat: DefaultFormat = DefaultFormat.SameAsOriginal,
    @SerialName("snapStepDegrees") val snapStepDegrees: Int = SnapSteps.DEFAULT,
    @SerialName("hapticTickOnSnap") val hapticTickOnSnap: Boolean = true,
    @SerialName("snapToLayers") val snapToLayers: Boolean = true,
    @SerialName("loupe") val loupe: Boolean = true,
    @SerialName("defaultStyle") val defaultStyle: JsonElement? = null,
    @SerialName("defaultBrush") val defaultBrush: JsonElement? = null,
    @SerialName("recentColors") val recentColors: JsonElement? = null,
)

@Serializable
internal data class BrushDto(
    @SerialName("width") val width: Float = Brush.DEFAULT_WIDTH,
    @SerialName("tip") val tip: TipDto = TipDto.Round,
    @SerialName("caps") val caps: CapsDto = CapsDto.Round,
    @SerialName("fixedSizeOnScreen") val fixedSizeOnScreen: Boolean = false,
)

internal fun Settings.toDto(json: Json): SettingsDto =
    SettingsDto(
        formatVersion = Settings.FORMAT_VERSION,
        themeMode = themeMode,
        saveTarget = saveTarget,
        defaultFormat = defaultFormat,
        snapStepDegrees = snapStepDegrees,
        hapticTickOnSnap = hapticTickOnSnap,
        snapToLayers = snapToLayers,
        loupe = loupe,
        defaultStyle = json.encodeToJsonElement(StyleDto.serializer(), coerceStyle(defaultStyle).toDto()),
        defaultBrush = json.encodeToJsonElement(BrushDto.serializer(), coerceBrush(defaultBrush).toDto()),
        recentColors =
            json.encodeToJsonElement(
                ListSerializer(String.serializer()),
                RecentColours.coerce(recentColours).map(::formatColor),
            ),
    )

internal fun SettingsDto.toDomain(json: Json): Settings =
    Settings(
        formatVersion = formatVersion,
        themeMode = themeMode,
        saveTarget = saveTarget,
        defaultFormat = defaultFormat,
        snapStepDegrees = SnapSteps.coerce(snapStepDegrees),
        hapticTickOnSnap = hapticTickOnSnap,
        snapToLayers = snapToLayers,
        loupe = loupe,
        defaultStyle =
            readOrNull(defaultStyle) { coerceStyle(json.decodeFromJsonElement(StyleDto.serializer(), it).toDomain()) }
                ?: RedactionStyle.Solid(),
        defaultBrush =
            readOrNull(
                defaultBrush,
            ) { coerceBrush(json.decodeFromJsonElement(BrushDto.serializer(), it).toDomain()) } ?: Brush(),
        recentColours = readOrNull(recentColors) { readColours(json, it) } ?: emptyList(),
    )

private fun <T> readOrNull(
    element: JsonElement?,
    read: (JsonElement) -> T,
): T? {
    if (element == null) return null
    return try {
        read(element)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }
}

// A bad entry drops alone, so one unreadable colour keeps the others
private fun readColours(
    json: Json,
    element: JsonElement,
): List<Int> {
    val texts = json.decodeFromJsonElement(ListSerializer(JsonElement.serializer()), element)
    return RecentColours.coerce(
        texts.mapNotNull { entry ->
            readOrNull(entry) { parseColor(json.decodeFromJsonElement(String.serializer(), it)) }
        },
    )
}

private fun coerceStyle(style: RedactionStyle): RedactionStyle =
    when (style) {
        is RedactionStyle.Solid -> RedactionStyle.Solid(style.rgb and 0xFFFFFF)
        is RedactionStyle.Blur -> RedactionStyle.Blur(Strength.coerce(style.strength))
        is RedactionStyle.Pixelate -> RedactionStyle.Pixelate(Strength.coerce(style.strength))
        RedactionStyle.SmartFill -> style
    }

private fun coerceBrush(brush: Brush): Brush = brush.copy(width = Brush.coerceWidth(brush.width))

private fun Brush.toDto() =
    BrushDto(
        width = width,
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
        fixedSizeOnScreen = fixedSizeOnScreen,
    )

private fun BrushDto.toDomain() =
    Brush(
        width = width,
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
        fixedSizeOnScreen = fixedSizeOnScreen,
    )
