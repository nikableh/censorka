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
import moe.nikableh.censorka.data.format.TextLookDto
import moe.nikableh.censorka.data.format.formatColor
import moe.nikableh.censorka.data.format.parseColor
import moe.nikableh.censorka.data.format.toDomain
import moe.nikableh.censorka.data.format.toDto
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RecentColours
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.document.TextSize
import moe.nikableh.censorka.domain.settings.DefaultFormat
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.domain.settings.ThemeMode

/*
 * settings.json, written the way draft.json writes styles and colours. Version 6 added lastColour,
 * blurStrength and pixelateStrength, and the brush's sizePercent became a share of the image. Version 8 dropped
 * version 7's alwaysRemovedSeen. Version 9 added styleHintDismissed. Version 10 added
 * eraserSizePercent. Version 11 added textLook and textSizePercent. Versions from 10 on are read, with defaults for
 * what they lack. The style keys each read on their own and fall back to their default, so one value this build
 * cannot read never resets the rest of the file.
 */

@Serializable
internal data class SettingsDto(
    @SerialName("formatVersion") val formatVersion: Int = Settings.FORMAT_VERSION,
    @SerialName("themeMode") val themeMode: ThemeMode = ThemeMode.System,
    @SerialName("defaultFormat") val defaultFormat: DefaultFormat = DefaultFormat.SameAsOriginal,
    @SerialName("snapStepDegrees") val snapStepDegrees: Int = SnapSteps.DEFAULT,
    @SerialName("hapticTickOnSnap") val hapticTickOnSnap: Boolean = true,
    @SerialName("snapToLayers") val snapToLayers: Boolean = true,
    // The key from before the rename, which files written since version 1.0.0 have
    @SerialName("loupe") val magnifier: Boolean = true,
    @SerialName("styleHintDismissed") val styleHintDismissed: Boolean = false,
    @SerialName("defaultStyle") val defaultStyle: JsonElement? = null,
    @SerialName("defaultBrush") val defaultBrush: JsonElement? = null,
    @SerialName("eraserSizePercent") val eraserSizePercent: JsonElement? = null,
    @SerialName("recentColors") val recentColors: JsonElement? = null,
    @SerialName("lastColour") val lastColour: JsonElement? = null,
    @SerialName("blurStrength") val blurStrength: JsonElement? = null,
    @SerialName("pixelateStrength") val pixelateStrength: JsonElement? = null,
    @SerialName("textLook") val textLook: JsonElement? = null,
    @SerialName("textSizePercent") val textSizePercent: JsonElement? = null,
)

@Serializable
internal data class BrushDto(
    @SerialName("sizePercent") val sizePercent: Float = Brush.DEFAULT_SIZE,
    @SerialName("caps") val caps: CapsDto = CapsDto.Round,
)

internal fun Settings.toDto(json: Json): SettingsDto =
    SettingsDto(
        formatVersion = Settings.FORMAT_VERSION,
        themeMode = themeMode,
        defaultFormat = defaultFormat,
        snapStepDegrees = snapStepDegrees,
        hapticTickOnSnap = hapticTickOnSnap,
        snapToLayers = snapToLayers,
        magnifier = magnifier,
        styleHintDismissed = styleHintDismissed,
        defaultStyle = json.encodeToJsonElement(StyleDto.serializer(), coerceStyle(defaultStyle).toDto()),
        defaultBrush = json.encodeToJsonElement(BrushDto.serializer(), coerceBrush(defaultBrush).toDto()),
        eraserSizePercent = json.encodeToJsonElement(Float.serializer(), Brush.coerceSize(eraserSize)),
        recentColors =
            json.encodeToJsonElement(
                ListSerializer(String.serializer()),
                RecentColours.coerce(recentColours).map(::formatColor),
            ),
        lastColour = json.encodeToJsonElement(String.serializer(), formatColor(lastColour and RGB)),
        blurStrength = json.encodeToJsonElement(Float.serializer(), Strength.coerce(blurStrength)),
        pixelateStrength = json.encodeToJsonElement(Float.serializer(), Strength.coerce(pixelateStrength)),
        textLook = json.encodeToJsonElement(TextLookDto.serializer(), textLook.toDto()),
        textSizePercent = json.encodeToJsonElement(Float.serializer(), TextSize.coerce(textSize)),
    )

internal fun SettingsDto.toDomain(json: Json): Settings =
    Settings(
        formatVersion = formatVersion,
        themeMode = themeMode,
        defaultFormat = defaultFormat,
        snapStepDegrees = SnapSteps.coerce(snapStepDegrees),
        hapticTickOnSnap = hapticTickOnSnap,
        snapToLayers = snapToLayers,
        magnifier = magnifier,
        styleHintDismissed = styleHintDismissed,
        defaultStyle =
            readOrNull(defaultStyle) { coerceStyle(json.decodeFromJsonElement(StyleDto.serializer(), it).toDomain()) }
                ?: RedactionStyle.Solid(),
        defaultBrush =
            readOrNull(
                defaultBrush,
            ) { coerceBrush(json.decodeFromJsonElement(BrushDto.serializer(), it).toDomain()) } ?: Brush(),
        eraserSize =
            readOrNull(eraserSizePercent) { Brush.coerceSize(json.decodeFromJsonElement(Float.serializer(), it)) }
                ?: Brush.DEFAULT_SIZE,
        recentColours = readOrNull(recentColors) { readColours(json, it) } ?: emptyList(),
        lastColour =
            readOrNull(lastColour) { parseColor(json.decodeFromJsonElement(String.serializer(), it)) and RGB }
                ?: RedactionStyle.BLACK,
        blurStrength = readOrNull(blurStrength) { readStrength(json, it) } ?: Strength.DEFAULT,
        pixelateStrength = readOrNull(pixelateStrength) { readStrength(json, it) } ?: Strength.DEFAULT,
        textLook = readOrNull(textLook) { json.decodeFromJsonElement(TextLookDto.serializer(), it).toDomain() } ?: TextLook(),
        textSize = readOrNull(textSizePercent) { TextSize.coerce(json.decodeFromJsonElement(Float.serializer(), it)) } ?: TextSize.DEFAULT,
    )

private fun readStrength(
    json: Json,
    element: JsonElement,
): Float = Strength.coerce(json.decodeFromJsonElement(Float.serializer(), element))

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
        is RedactionStyle.Solid -> RedactionStyle.Solid(style.rgb and RGB)
        is RedactionStyle.Blur -> RedactionStyle.Blur(Strength.coerce(style.strength))
        is RedactionStyle.Pixelate -> RedactionStyle.Pixelate(Strength.coerce(style.strength))
        RedactionStyle.SmartFill -> style
    }

private fun coerceBrush(brush: Brush): Brush = brush.copy(sizePercent = Brush.coerceSize(brush.sizePercent))

private fun Brush.toDto() =
    BrushDto(
        sizePercent = sizePercent,
        caps =
            when (caps) {
                EndCaps.Round -> CapsDto.Round
                EndCaps.Flat -> CapsDto.Flat
            },
    )

private fun BrushDto.toDomain() =
    Brush(
        sizePercent = sizePercent,
        caps =
            when (caps) {
                CapsDto.Round -> EndCaps.Round
                CapsDto.Flat -> EndCaps.Flat
            },
    )

private const val RGB = 0xFFFFFF
