package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.document.StyleKind

/** What style sheets keep across kind switches: the last solid colour and the last blur or pixelate strength. */
internal data class StyleMemory(
    val rgb: Int = RedactionStyle.BLACK,
    val strength: Float = Strength.DEFAULT,
) {
    fun remember(style: RedactionStyle): StyleMemory =
        when (style) {
            is RedactionStyle.Solid -> copy(rgb = style.rgb)
            is RedactionStyle.Blur -> copy(strength = style.strength)
            is RedactionStyle.Pixelate -> copy(strength = style.strength)
            RedactionStyle.SmartFill -> this
        }

    fun styleOf(kind: StyleKind): RedactionStyle =
        when (kind) {
            StyleKind.Solid -> RedactionStyle.Solid(rgb)
            StyleKind.Blur -> RedactionStyle.Blur(strength)
            StyleKind.Pixelate -> RedactionStyle.Pixelate(strength)
            StyleKind.SmartFill -> RedactionStyle.SmartFill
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
