package moe.nikableh.censorka.domain.document

enum class StyleKind {
    Solid,
    Blur,
    Pixelate,
    SmartFill,
}

/** The four redaction styles. No others are planned. */
sealed interface RedactionStyle {
    val kind: StyleKind

    /** [rgb] is opaque 0xRRGGBB. */
    data class Solid(
        val rgb: Int = BLACK,
    ) : RedactionStyle {
        override val kind: StyleKind get() = StyleKind.Solid
    }

    data class Blur(
        val strength: Float = Strength.DEFAULT,
    ) : RedactionStyle {
        override val kind: StyleKind get() = StyleKind.Blur
    }

    data class Pixelate(
        val strength: Float = Strength.DEFAULT,
    ) : RedactionStyle {
        override val kind: StyleKind get() = StyleKind.Pixelate
    }

    /** Paints the median colour of the source pixels under the layer, worked out at render time. */
    data object SmartFill : RedactionStyle {
        override val kind: StyleKind get() = StyleKind.SmartFill
    }

    companion object {
        const val BLACK: Int = 0x000000
    }
}

/**
 * Blur and pixelate strength as a slider position from 0 to 1. 0 is the strength floor and 1 is 4 times the floor,
 * so the value stays meaningful when a layer is resized and the floor moves with it.
 */
object Strength {
    const val MIN: Float = 0f
    const val MAX: Float = 1f

    /** 2 times the floor. */
    const val DEFAULT: Float = 1f / 3f

    fun coerce(value: Float): Float = if (value.isNaN()) DEFAULT else value.coerceIn(MIN, MAX)
}
