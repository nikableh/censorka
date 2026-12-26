package moe.nikableh.censorka.data.format

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import moe.nikableh.censorka.domain.document.BuiltInFont
import moe.nikableh.censorka.domain.document.TextAlignment
import moe.nikableh.censorka.domain.document.TextBackground
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.document.TextOutline
import moe.nikableh.censorka.domain.document.TextRanges
import moe.nikableh.censorka.domain.document.TextShadow

/** The Text sheet's settings, in the draft on each text and in Settings as last used. */
@Serializable
@SerialName("textLook")
internal data class TextLookDto(
    @SerialName("font") val font: TextFontDto,
    @SerialName("weight") val weight: Int,
    @SerialName("width") val width: Int,
    @SerialName("italic") val italic: Boolean = false,
    @SerialName("underline") val underline: Boolean = false,
    @SerialName("strikethrough") val strikethrough: Boolean = false,
    @SerialName("capitals") val capitals: Boolean = false,
    @SerialName("alignment") val alignment: TextAlignmentDto,
    @SerialName("letterSpacing") val letterSpacing: Int,
    @SerialName("lineSpacing") val lineSpacing: Float,
    @SerialName("color") val color: String,
    @SerialName("opacity") val opacity: Int,
    @SerialName("outline") val outline: TextOutlineDto,
    @SerialName("shadow") val shadow: TextShadowDto,
    @SerialName("background") val background: TextBackgroundDto,
)

@Serializable
internal sealed interface TextFontDto {
    @Serializable
    @SerialName("builtIn")
    data class BuiltIn(
        @SerialName("name") val name: BuiltInFontDto,
    ) : TextFontDto

    @Serializable
    @SerialName("phone")
    data class Phone(
        @SerialName("family") val family: String,
    ) : TextFontDto

    @Serializable
    @SerialName("added")
    data class Added(
        @SerialName("name") val name: String,
    ) : TextFontDto
}

@Serializable
internal enum class BuiltInFontDto {
    @SerialName("robotoFlex")
    RobotoFlex,

    @SerialName("robotoMono")
    RobotoMono,

    @SerialName("comicRelief")
    ComicRelief,

    @SerialName("tinos")
    Tinos,

    @SerialName("oswald")
    Oswald,

    @SerialName("lobster")
    Lobster,
}

@Serializable
internal enum class TextAlignmentDto {
    @SerialName("left")
    Left,

    @SerialName("centre")
    Centre,

    @SerialName("right")
    Right,
}

@Serializable
@SerialName("textOutline")
internal data class TextOutlineDto(
    @SerialName("on") val on: Boolean,
    @SerialName("color") val color: String,
    @SerialName("thickness") val thickness: Int,
)

@Serializable
@SerialName("textShadow")
internal data class TextShadowDto(
    @SerialName("on") val on: Boolean,
    @SerialName("color") val color: String,
    @SerialName("blur") val blur: Int,
    @SerialName("distance") val distance: Int,
    @SerialName("angle") val angle: Int,
)

@Serializable
@SerialName("textBackground")
internal data class TextBackgroundDto(
    @SerialName("on") val on: Boolean,
    @SerialName("color") val color: String,
    @SerialName("padding") val padding: Int,
    @SerialName("roundness") val roundness: Int,
)

internal fun TextLook.toDto(): TextLookDto =
    TextLookDto(
        font = font.toDto(),
        weight = weight.within(TextRanges.weight),
        width = width.within(TextRanges.width),
        italic = italic,
        underline = underline,
        strikethrough = strikethrough,
        capitals = capitals,
        alignment = TextAlignmentDto.entries[alignment.ordinal],
        letterSpacing = letterSpacing.within(TextRanges.letterSpacing),
        lineSpacing = lineSpacing.spacing(),
        color = formatColor(rgb),
        opacity = opacity.within(TextRanges.opacity),
        outline = TextOutlineDto(outline.on, formatColor(outline.rgb), outline.thickness.within(TextRanges.outline)),
        shadow =
            TextShadowDto(
                on = shadow.on,
                color = formatColor(shadow.rgb),
                blur = shadow.blur.within(TextRanges.shadowBlur),
                distance = shadow.distance.within(TextRanges.shadowDistance),
                angle = shadow.angle.within(TextRanges.angle),
            ),
        background =
            TextBackgroundDto(
                on = background.on,
                color = formatColor(background.rgb),
                padding = background.padding.within(TextRanges.padding),
                roundness = background.roundness.within(TextRanges.roundness),
            ),
    )

internal fun TextLookDto.toDomain(): TextLook =
    TextLook(
        font = font.toDomain(),
        weight = weight.within(TextRanges.weight),
        width = width.within(TextRanges.width),
        italic = italic,
        underline = underline,
        strikethrough = strikethrough,
        capitals = capitals,
        alignment = TextAlignment.entries[alignment.ordinal],
        letterSpacing = letterSpacing.within(TextRanges.letterSpacing),
        lineSpacing = lineSpacing.spacing(),
        rgb = parseColor(color),
        opacity = opacity.within(TextRanges.opacity),
        outline = TextOutline(parseColor(outline.color), outline.thickness.within(TextRanges.outline), outline.on),
        shadow =
            TextShadow(
                rgb = parseColor(shadow.color),
                blur = shadow.blur.within(TextRanges.shadowBlur),
                distance = shadow.distance.within(TextRanges.shadowDistance),
                angle = shadow.angle.within(TextRanges.angle),
                on = shadow.on,
            ),
        background =
            TextBackground(
                rgb = parseColor(background.color),
                padding = background.padding.within(TextRanges.padding),
                roundness = background.roundness.within(TextRanges.roundness),
                on = background.on,
            ),
    )

private fun TextFont.toDto(): TextFontDto =
    when (this) {
        is TextFont.BuiltIn -> TextFontDto.BuiltIn(BuiltInFontDto.entries[font.ordinal])
        is TextFont.Phone -> TextFontDto.Phone(family)
        is TextFont.Added -> TextFontDto.Added(name)
    }

private fun TextFontDto.toDomain(): TextFont =
    when (this) {
        is TextFontDto.BuiltIn -> TextFont.BuiltIn(BuiltInFont.entries[name.ordinal])
        is TextFontDto.Phone -> TextFont.Phone(family)
        is TextFontDto.Added -> TextFont.Added(name)
    }

private fun Int.within(range: IntRange): Int = if (this in range) this else throw FormatException("$this is not in $range")

private fun Float.spacing(): Float = if (this in TextRanges.lineSpacing) this else throw FormatException("Bad line spacing $this")
