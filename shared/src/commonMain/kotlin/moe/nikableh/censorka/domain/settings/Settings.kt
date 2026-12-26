package moe.nikableh.censorka.domain.settings

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.document.TextSize

@Serializable
enum class ThemeMode {
    @SerialName("system")
    System,

    @SerialName("light")
    Light,

    @SerialName("dark")
    Dark,
}

@Serializable
enum class DefaultFormat {
    @SerialName("sameAsOriginal")
    SameAsOriginal,

    @SerialName("png")
    Png,

    @SerialName("jpeg")
    Jpeg,

    @SerialName("webp")
    Webp,
}

/** Ruler snap steps in degrees. Each divides 90, so the ruler always reaches 0, 90 and 180. */
object SnapSteps {
    val all: List<Int> = listOf(5, 10, 15, 30, 45, 90)
    const val DEFAULT: Int = 15

    fun coerce(degrees: Int): Int = if (degrees in all) degrees else DEFAULT
}

/**
 * Everything in the settings file. The file format lives in `data/settings`, and a change to it bumps
 * [FORMAT_VERSION]. The style fields hold what was last used, in the editor or in Settings, so there are no separate
 * defaults for them.
 */
data class Settings(
    val formatVersion: Int = FORMAT_VERSION,
    val themeMode: ThemeMode = ThemeMode.System,
    val defaultFormat: DefaultFormat = DefaultFormat.SameAsOriginal,
    val snapStepDegrees: Int = SnapSteps.DEFAULT,
    val hapticTickOnSnap: Boolean = true,
    val snapToLayers: Boolean = true,
    val magnifier: Boolean = true,
    /** "Got it" was tapped on the style sheet's blur and pixelate hint, which then never shows again. */
    val styleHintDismissed: Boolean = false,
    /** The style new layers get, as the Redaction style sheet last left it. */
    val defaultStyle: RedactionStyle = RedactionStyle.Solid(),
    /** The brush last used. */
    val defaultBrush: Brush = Brush(),
    /** The eraser's size last used, a percent as [Brush.sizePercent] is. It has the brush's caps. */
    val eraserSize: Float = Brush.DEFAULT_SIZE,
    /** The solid colour a style sheet last had, which Solid comes back in. Opaque 0xRRGGBB. */
    val lastColour: Int = RedactionStyle.BLACK,
    /** The blur strength a style sheet last had, which Blur comes back at. */
    val blurStrength: Float = Strength.DEFAULT,
    /** The pixelate strength a style sheet last had, which Pixelate comes back at. */
    val pixelateStrength: Float = Strength.DEFAULT,
    /** Picked and custom solid colours, newest first, at most [RecentColours.MAX]. */
    val recentColours: List<Int> = emptyList(),
    /** The look the last text got, which the next one starts with. */
    val textLook: TextLook = TextLook(),
    /** The size of the last text, as [TextSize] counts it. */
    val textSize: Float = TextSize.DEFAULT,
) {
    companion object {
        const val FORMAT_VERSION: Int = 11

        /** What version 1.0.0 of the app writes. It never goes up. */
        const val OLDEST_VERSION: Int = 10
    }
}
