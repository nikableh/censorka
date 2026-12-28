package moe.nikableh.censorka.ui.export

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.FileLimit
import moe.nikableh.censorka.domain.export.Resize
import moe.nikableh.censorka.domain.export.ResizeLimits
import moe.nikableh.censorka.domain.export.percentOf
import moe.nikableh.censorka.domain.export.ratio
import moe.nikableh.censorka.domain.export.sizeFor
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.ui.SizeFields
import moe.nikableh.censorka.ui.toCount

/**
 * What the dialog from Export's Resize row holds, for an image of [image] pixels. [percent] and [sides] name one size, and what is typed in
 * one shows in the other. With Keep ratio off no percentage names it, so [percent] is empty then.
 */
data class ResizeEdit(
    val image: ImageSize,
    val format: ExportFormat,
    /** What Set applies. It stays as it was until something is typed, so a size worked out before a crop is not fixed by a look at it. */
    val resize: Resize?,
    val percent: String,
    val sides: SizeFields,
    /** The one typed last, or null when nothing was, and then all the fields show what they are given. */
    val typing: Typing? = null,
    val limited: Boolean = false,
    /** The Limit file size field, which keeps its number while the switch is off. */
    val kilobytes: String,
) {
    enum class Typing { Percent, Side }

    private val limits = ResizeLimits(image, format)
    val keepsRatio: Boolean get() = sides.ratio != null
    val percents: IntRange get() = limits.percents
    val kilobyteRange: IntRange get() = FileLimit.MIN_KILOBYTES..FileLimit.MAX_KILOBYTES

    /** What each side takes with the other one as it is. */
    val sideRanges: Map<SizeSide, IntRange> =
        SizeSide.entries.associateWith { side ->
            if (keepsRatio) limits.range(side) else limits.range(side, sides.pixels(side.other) ?: 1)
        }
    val percentRefused: Boolean = typing == Typing.Percent && percent.toCount().let { it == null || it !in percents }
    val sidesRefused: Set<SizeSide> = if (typing == Typing.Side) sides.refused(sideRanges) else emptySet()
    val kilobytesRefused: Boolean = limited && kilobytes.toCount().let { it == null || it !in kilobyteRange }

    /** The size Set gives, before any file size limit, or null while a field holds no size. */
    val size: ImageSize? get() = if (percentRefused || sidesRefused.isNotEmpty()) null else sides.size

    val maxKilobytes: Int? get() = if (limited) kilobytes.toCount() else null

    val confirm: Availability =
        if (size == null || kilobytesRefused) Availability.Unavailable(UnavailableReason.PixelsOutOfRange) else Availability.Available

    /** Typed with Keep ratio off, it turns that on, since a percentage keeps the ratio. */
    fun percentTyped(text: String): ResizeEdit {
        if (text == percent) return this
        val count = text.toCount()
        val size = count?.let(limits::scaled)
        return copy(
            resize = count?.let(Resize::Percent),
            percent = text,
            sides = size?.let { SizeFields(it, image.ratio) } ?: SizeFields("", "", ratio = image.ratio),
            typing = Typing.Percent,
        )
    }

    fun sideTyped(
        side: SizeSide,
        text: String,
    ): ResizeEdit = if (text == sides.text(side)) this else withSides(sides.typed(side, text))

    /** Turned on, the side typed last stays and the other one follows it again. */
    fun keepingRatio(keep: Boolean): ResizeEdit =
        when {
            keep == keepsRatio -> this

            keep -> withSides(sides.following(image.ratio))

            // Nothing is stretched yet, so what was typed stands until a side is
            else -> copy(percent = "", sides = sides.keeping(null), typing = null)
        }

    fun limiting(limit: Boolean): ResizeEdit = copy(limited = limit)

    fun kilobytesTyped(text: String): ResizeEdit = copy(kilobytes = text)

    /** The image's own size and no file size limit. */
    fun original(): ResizeEdit =
        copy(
            resize = null,
            percent = "100",
            sides = SizeFields(image, image.ratio),
            typing = null,
            limited = false,
        )

    private fun withSides(sides: SizeFields): ResizeEdit {
        val size = sides.size
        return copy(
            resize =
                when {
                    size == null -> null
                    sides.ratio == null -> Resize.Exact(size)
                    else -> sides.pixels(sides.typing)?.let { Resize.Side(sides.typing, it) }
                },
            percent = if (sides.ratio == null) "" else size?.percentOf(image)?.toString().orEmpty(),
            sides = sides,
            typing = Typing.Side,
        )
    }

    companion object {
        fun of(
            choices: ExportChoices,
            image: ImageSize,
            format: ExportFormat,
        ): ResizeEdit {
            val size = choices.resize.sizeFor(image, format)
            val percent = size.percentOf(image)
            return ResizeEdit(
                image = image,
                format = format,
                resize = choices.resize,
                percent = percent?.toString().orEmpty(),
                sides = SizeFields(size, image.ratio.takeIf { percent != null }),
                limited = choices.maxKilobytes != null,
                kilobytes = "${choices.maxKilobytes ?: FileLimit.DEFAULT_KILOBYTES}",
            )
        }
    }
}
