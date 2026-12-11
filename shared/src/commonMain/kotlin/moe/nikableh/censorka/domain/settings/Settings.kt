package moe.nikableh.censorka.domain.settings

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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

/** The settings file. A format change bumps [formatVersion] and adds a fixture. */
@Serializable
data class Settings(
    val formatVersion: Int = FORMAT_VERSION,
    val themeMode: ThemeMode = ThemeMode.System,
    val saveTarget: SaveTarget = SaveTarget.Album,
    val defaultFormat: DefaultFormat = DefaultFormat.SameAsOriginal,
    val snapStepDegrees: Int = SnapSteps.DEFAULT,
    val hapticTickOnSnap: Boolean = true,
    val snapToLayers: Boolean = true,
    val loupe: Boolean = true,
) {
    companion object {
        const val FORMAT_VERSION: Int = 1
    }
}
