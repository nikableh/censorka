package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.settings.Settings

/**
 * What style sheets keep across kind switches: the last solid colour, and the last blur and pixelate strength, each
 * its own. Settings keep it too, so it outlives a restart.
 */
internal data class StyleMemory(
    val rgb: Int = RedactionStyle.BLACK,
    val blurStrength: Float = Strength.DEFAULT,
    val pixelateStrength: Float = Strength.DEFAULT,
) {
    fun remember(style: RedactionStyle): StyleMemory =
        when (style) {
            is RedactionStyle.Solid -> copy(rgb = style.rgb)
            is RedactionStyle.Blur -> copy(blurStrength = style.strength)
            is RedactionStyle.Pixelate -> copy(pixelateStrength = style.strength)
            RedactionStyle.SmartFill -> this
        }

    fun styleOf(kind: StyleKind): RedactionStyle =
        when (kind) {
            StyleKind.Solid -> RedactionStyle.Solid(rgb)
            StyleKind.Blur -> RedactionStyle.Blur(blurStrength)
            StyleKind.Pixelate -> RedactionStyle.Pixelate(pixelateStrength)
            StyleKind.SmartFill -> RedactionStyle.SmartFill
        }

    fun writeTo(settings: Settings): Settings =
        settings.copy(lastColour = rgb, blurStrength = blurStrength, pixelateStrength = pixelateStrength)

    companion object {
        /** What [settings] kept. The style new layers get wins over the kept value of its own kind. */
        fun of(settings: Settings): StyleMemory =
            StyleMemory(settings.lastColour, settings.blurStrength, settings.pixelateStrength).remember(settings.defaultStyle)
    }
}

internal fun RedactionStyle.withStrength(strength: Float): RedactionStyle =
    when (this) {
        is RedactionStyle.Blur -> RedactionStyle.Blur(Strength.coerce(strength))
        is RedactionStyle.Pixelate -> RedactionStyle.Pixelate(Strength.coerce(strength))
        else -> this
    }

/** Frame 33 opened on [rgb]. */
internal fun customColourDialog(rgb: Int): EditorDialog.CustomColour =
    EditorDialog.CustomColour(rgb, (rgb and RGB).toString(HEX).uppercase().padStart(6, '0'), Availability.Available)

/** The colour in the hex field. Only for a dialog whose Confirm is available. */
internal fun EditorDialog.CustomColour.typedRgb(): Int = text.trim().removePrefix("#").toInt(HEX)

private const val RGB = 0xFFFFFF
private const val HEX = 16
