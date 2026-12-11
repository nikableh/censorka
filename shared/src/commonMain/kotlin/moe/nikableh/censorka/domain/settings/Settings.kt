package moe.nikableh.censorka.domain.settings

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.RedactionStyle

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
enum class SaveTarget {
    @SerialName("album")
    Album,

    @SerialName("sameFolder")
    SameFolder,

    @SerialName("overwrite")
    Overwrite,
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
    val all: List<Int> = listOf(1, 5, 10, 15, 30, 45, 90)
    const val DEFAULT: Int = 15

    fun coerce(degrees: Int): Int = if (degrees in all) degrees else DEFAULT
}

/**
 * Everything in the settings file. The file format lives in `data/settings`, and a change to it bumps
 * [FORMAT_VERSION] and adds a fixture.
 */
data class Settings(
    val formatVersion: Int = FORMAT_VERSION,
    val themeMode: ThemeMode = ThemeMode.System,
    val saveTarget: SaveTarget = SaveTarget.Album,
    val defaultFormat: DefaultFormat = DefaultFormat.SameAsOriginal,
    val snapStepDegrees: Int = SnapSteps.DEFAULT,
    val hapticTickOnSnap: Boolean = true,
    val snapToLayers: Boolean = true,
    val loupe: Boolean = true,
    /** The style new layers start with. The editor writes it back when its style sheet closes. */
    val defaultStyle: RedactionStyle = RedactionStyle.Solid(),
    /** The editor writes it back when its brush sheet closes. */
    val defaultBrush: Brush = Brush(),
    /** Picked and custom solid colours, newest first, at most [RecentColours.MAX]. */
    val recentColours: List<Int> = emptyList(),
) {
    companion object {
        const val FORMAT_VERSION: Int = 2
    }
}
