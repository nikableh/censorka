package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.MIN_LAYER_SIZE
import moe.nikableh.censorka.domain.text.FontTraits

/** The fonts that come with the app. */
enum class BuiltInFont {
    RobotoFlex,
    RobotoMono,
    ComicRelief,
    Tinos,
    Oswald,
    Lobster,
}

/** The font a text asks for. One that is gone stays named here, so it comes back with the font. */
sealed interface TextFont {
    companion object {
        /** The font a text shows in when its own is gone. */
        val StandIn: TextFont = BuiltIn(BuiltInFont.RobotoFlex)
    }

    data class BuiltIn(
        val font: BuiltInFont,
    ) : TextFont

    /** A [family] of the phone. */
    data class Phone(
        val family: String,
    ) : TextFont

    /** A font file the user added, by the full [name] it gives itself. */
    data class Added(
        val name: String,
    ) : TextFont
}

enum class TextAlignment {
    Left,
    Centre,
    Right,
}

/** A line round the letters, drawn under their fill. [thickness] is in percent of the text's size, half of it outside. */
data class TextOutline(
    val rgb: Int = WHITE,
    val thickness: Int = 8,
    val on: Boolean = false,
)

/** [blur] and [distance] are in percent of the text's size. [angle] is where it falls, clockwise from the right. */
data class TextShadow(
    val rgb: Int = RedactionStyle.BLACK,
    val blur: Int = 10,
    val distance: Int = 8,
    val angle: Int = 45,
    val on: Boolean = false,
)

/** A box behind the letters. [padding] is in percent of the text's size, [roundness] of the most its corners can round. */
data class TextBackground(
    val rgb: Int = PAPER,
    val padding: Int = 30,
    val roundness: Int = 0,
    val on: Boolean = false,
)

/** How a text looks at any size: everything the Text sheet sets but the size. Colours are opaque 0xRRGGBB. */
data class TextLook(
    val font: TextFont = TextFont.BuiltIn(BuiltInFont.RobotoFlex),
    val weight: Int = REGULAR_WEIGHT,
    /** In percent of the font's normal width. */
    val width: Int = NORMAL_WIDTH,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val capitals: Boolean = false,
    val alignment: TextAlignment = TextAlignment.Centre,
    /** Space added after each letter, in percent of the size. */
    val letterSpacing: Int = 0,
    /** From one line to the next, in sizes. */
    val lineSpacing: Float = 1.25f,
    val rgb: Int = RedactionStyle.BLACK,
    /** Of the letters with their outline and shadow, in percent. It reaches the export. */
    val opacity: Int = 100,
    val outline: TextOutline = TextOutline(),
    val shadow: TextShadow = TextShadow(),
    val background: TextBackground = TextBackground(),
) {
    /** What the letters stand off the sides of their box, in sizes. */
    val paddingAcross: Float get() = if (background.on) background.padding / 100f else 0f

    /** The same above and below, where the line spacing already leaves some room. */
    val paddingDown: Float get() = paddingAcross / 3f

    /** How far outline and shadow, and letters that leave their line, may draw past the box, in sizes. */
    val overhang: Float
        get() {
            val line = if (outline.on) outline.thickness / 200f else 0f
            val fall = if (shadow.on) (shadow.distance + shadow.blur * BLUR_REACH) / 100f else 0f
            return LETTER_OVERHANG + line + fall
        }

    /** [words] as they are drawn. Every letter stays one letter, so a caret among the typed ones stands right among these. */
    fun shown(words: String): String {
        if (!capitals) return words
        return buildString(words.length) { words.forEach { append(it.uppercase().singleOrNull() ?: it) } }
    }

    /** With the outline on or off. One that would not show on letters of its colour gets another. */
    fun outlined(on: Boolean): TextLook =
        copy(outline = outline.copy(on = on, rgb = if (on && outline.rgb == rgb) contrasting(rgb) else outline.rgb))

    /** With the box behind the letters on or off, and never in their colour as it is turned on. */
    fun backed(on: Boolean): TextLook =
        copy(background = background.copy(on = on, rgb = if (on && background.rgb == rgb) contrasting(rgb) else background.rgb))

    /** Roboto Flex set as the font of old memes, which the list of fonts offers as one of its own. */
    val isCondensedBlack: Boolean get() = font == TextFont.StandIn && weight == CONDENSED_BLACK_WEIGHT && width == CONDENSED_BLACK_WIDTH

    fun condensedBlack(): TextLook = copy(font = TextFont.StandIn, weight = CONDENSED_BLACK_WEIGHT, width = CONDENSED_BLACK_WIDTH)

    /**
     * Set in [font], which has [traits]. The weight stays, and the width too where the font has more than one. The two of
     * [condensedBlack] belong to it and go back to normal.
     */
    fun setIn(
        font: TextFont,
        traits: FontTraits,
    ): TextLook {
        val own = if (isCondensedBlack) copy(weight = REGULAR_WEIGHT, width = NORMAL_WIDTH) else this
        return own.copy(font = font, width = if (traits.widths == null) NORMAL_WIDTH else own.width)
    }

    companion object {
        private const val CONDENSED_BLACK_WEIGHT = 1000
        private const val CONDENSED_BLACK_WIDTH = 25
        const val REGULAR_WEIGHT: Int = 400
        const val NORMAL_WIDTH: Int = 100

        /** What a phone's screen holds many times over, so a pasted book does not stop the app. */
        const val MAX_WORDS: Int = 2_000

        /** A blur's sigma is a quarter of [TextShadow.blur], and three sigmas hold what shows of it. */
        private const val BLUR_REACH = 0.75f

        /** Swashes, stacked accents and slanted letters. */
        private const val LETTER_OVERHANG = 0.5f
    }
}

/** Black on light colours and white on dark ones. */
private fun contrasting(rgb: Int): Int {
    val light = 0.299f * (rgb shr 16 and 0xFF) + 0.587f * (rgb shr 8 and 0xFF) + 0.114f * (rgb and 0xFF)
    return if (light > 127) RedactionStyle.BLACK else WHITE
}

/** The size of a text, a share of the image's shorter side in percent, so one setting suits every image. */
object TextSize {
    const val DEFAULT: Float = 5f

    val scale = LogScale(min = 1f, max = 50f)

    fun coerce(percent: Float): Float = if (percent.isNaN()) DEFAULT else scale.coerce(percent)

    /** The share of an image of [imageSize] that [pixels] are. */
    fun percent(
        pixels: Float,
        imageSize: ImageSize,
    ): Float = coerce(pixels / imageSize.shorterSide * 100)

    /** In image pixels of an image of [imageSize]. */
    fun pixels(
        percent: Float,
        imageSize: ImageSize,
    ): Float = (imageSize.shorterSide * percent / 100).coerceAtLeast(MIN_LAYER_SIZE)
}

/** What each setting of a text may be. */
object TextRanges {
    val weight: IntRange = 1..1000
    val width: IntRange = 25..151
    val letterSpacing: IntRange = -10..100
    val lineSpacing: ClosedFloatingPointRange<Float> = 0.8f..2.5f
    val opacity: IntRange = 5..100
    val outline: IntRange = 1..30
    val shadowBlur: IntRange = 0..50
    val shadowDistance: IntRange = 0..50
    val angle: IntRange = 0..359
    val padding: IntRange = 0..100
    val roundness: IntRange = 0..100
}

private const val WHITE = 0xFFFFFF
private const val PAPER = 0xEDEBE3
