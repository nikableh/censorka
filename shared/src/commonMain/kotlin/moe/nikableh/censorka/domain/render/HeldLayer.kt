package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The picture taken apart round one layer, from [RedactionRenderer.renderHeld], so the canvas can put it together in each
 * frame with the layer where the finger has it. From the bottom: the preview, [rest]'s under, [near] outside the layer's
 * outline, [fill] inside it at the layer's preview opacity, then [rest]'s over with [over] in place of its part of it.
 */
class HeldRender internal constructor(
    val rest: HeldRest,
    /** The layer as it was rendered, which [fill] belongs to. */
    val shape: LayerShape,
    /**
     * The layer's colours over its box and past its edge too, opaque but for the clear parts of an added image. Null when
     * none of it is near the screen.
     */
    val fill: RenderedChange?,
    /** The fill's blocks stay on the image's grid while the layer moves over them. Any other fill moves along with it. */
    val fillStays: Boolean,
    /**
     * The lower layers drawn in one group with this one. Blurs have what the group shows under this layer too, which a
     * drag uncovers, and pixelated ones are transparent there.
     */
    val near: RenderedChange?,
    /** The layers above, where a blur or pixelate among them shows this layer through its effect. */
    val over: RenderedChange?,
)

/** What does not change while the layer moves. */
class HeldRest internal constructor(
    internal val from: Document,
    /** The size of the whole source at the scale these parts were rendered. */
    val frame: ImageSize,
    internal val within: PixelRect,
    internal val order: HeldOrder,
    /** Opaque where the preview shows otherwise than the layers under the held one do alone. */
    val under: RenderedChange?,
    /** The layers above, transparent where they let what lies under them through. */
    val over: RenderedChange?,
)

/** The paints drawn [below] and [above] the held layer. */
internal data class HeldOrder(
    val below: List<Paint>,
    val above: List<Paint>,
)

/**
 * Groups that have layers on both sides of a held one, as [steps] of the whole stack draw them, up to the last of those
 * groups. The two sides drawn apart would not fade one blur into the other.
 */
internal class SplitGroups(
    val steps: List<List<Paint>>,
    /** Their members below the held layer. */
    val lower: Set<Paint>,
    /** Their members above it. */
    val upper: Set<Paint>,
)

/** The groups among [steps] that this order takes apart, or null when it takes none. */
internal fun HeldOrder.splitGroups(steps: List<List<Paint>>): SplitGroups? {
    val lower = below.toSet()
    val upper = above.toSet()
    val last = steps.indexOfLast { step -> step.any(lower::contains) && step.any(upper::contains) }
    if (last < 0) return null
    val members = steps.filter { step -> step.any(lower::contains) && step.any(upper::contains) }.flatten().toSet()
    return SplitGroups(steps.take(last + 1), members intersect lower, members intersect upper)
}

/**
 * The visible [paints] round those of [held]. In a group each pixel shows its strongest member whatever the stack says,
 * so a stronger layer of the same kind goes above and a weaker one below, unless a layer between them keeps the two out
 * of one group.
 */
internal fun heldOrder(
    paints: List<Paint>,
    held: LayerId,
): HeldOrder {
    val first = paints.indexOfFirst { it.layer == held }
    val last = paints.indexOfLast { it.layer == held }
    val own = paints.subList(first, last + 1)
    val below = paints.subList(0, first)
    val above = paints.subList(last + 1, paints.size)
    val kind = own.first().style?.kind
    if (!own.first().isEffect || own.any { it.style?.kind != kind }) return HeldOrder(below, above)

    fun List<Paint>.part(other: Paint) = any { it.style?.kind != kind && it.meets(other) }
    val strongest = own.maxOf { it.effect }
    val weakest = own.minOf { it.effect }
    val raised =
        below.filterIndexed { i, paint ->
            paint.style?.kind == kind && paint.effect > strongest && !below.subList(i + 1, below.size).part(paint)
        }
    val lowered =
        above.filterIndexed { i, paint ->
            val between = above.subList(0, i)
            paint.style?.kind == kind && paint.effect <= weakest && !between.part(paint) && own.none(between::part)
        }
    return HeldOrder(below - raised.toSet() + lowered, raised + (above - lowered.toSet()))
}

/** The pixels of [area] that lie at ([left], [top]) of these on. */
internal fun Pixels.cut(
    area: PixelRect,
    left: Int,
    top: Int,
): Pixels {
    val cut = Pixels(area.width, area.height)
    for (y in 0 until area.height) {
        val start = (area.top - top + y) * width + area.left - left
        argb.copyInto(cut.argb, y * area.width, start, start + area.width)
    }
    return cut
}

internal fun Pixels.copy(): Pixels = Pixels(width, height, argb.copyOf())

/**
 * How much of what lies under [steps] still shows at each pixel of [width] by [height], from 0 to 1. A group covers what
 * its members add up to, at the highest opacity among them, as [Coverage] says.
 */
internal suspend fun shownThrough(
    steps: List<List<Paint>>,
    width: Int,
    height: Int,
    coverOf: suspend (Paint) -> Mask?,
): FloatArray {
    val through = FloatArray(width * height) { 1f }
    val sum = IntArray(width * height)
    val opacity = FloatArray(width * height)
    for (step in steps) {
        for (paint in step) {
            coverOf(paint)?.forEach(width, height) { index, coverage ->
                sum[index] = min(FULL, sum[index] + coverage)
                opacity[index] = max(opacity[index], paint.previewOpacity.coerceIn(0f, 1f))
            }
        }
        for (paint in step) {
            coverOf(paint)?.forEach(width, height) { index, _ ->
                through[index] *= 1f - sum[index] / FULL.toFloat() * opacity[index]
                sum[index] = 0
                opacity[index] = 0f
            }
        }
    }
    return through
}

/** What was drawn over [under] to give these pixels, where [through] of it still shows, with the rest as alpha. */
internal fun Pixels.drawnOver(
    under: Pixels,
    through: FloatArray,
): Pixels {
    val over = Pixels(width, height)
    for (i in argb.indices) {
        val alpha = ((1f - through[i]) * FULL).roundToInt()
        if (alpha == 0) continue
        var colour = alpha shl ALPHA_SHIFT
        for (shift in 0 until ALPHA_SHIFT step BITS) {
            val level = ((argb[i] shr shift and FULL) - through[i] * (under.argb[i] shr shift and FULL)) / (1f - through[i])
            colour = colour or (level.roundToInt().coerceIn(0, FULL) shl shift)
        }
        over.argb[i] = colour
    }
    return over
}

/** Draws [fill], which has its corner at ([left], [top]) here, through [mask] at [opacity]. */
internal fun Pixels.drawFill(
    fill: Pixels,
    left: Int,
    top: Int,
    mask: Mask,
    opacity: Float,
) = mask.forEach(width, height) { index, coverage ->
    val x = index % width - left
    val y = index / width - top
    if (x in 0 until fill.width && y in 0 until fill.height) {
        val colour = fill[x, y]
        val amount = coverage * opacity / FULL
        argb[index] = if (colour ushr ALPHA_SHIFT == FULL) blend(argb[index], colour, amount) else drawOver(argb[index], colour, amount)
    }
}

/** Runs [action] for each covered pixel inside [width] by [height], with its place in their rows. */
internal inline fun Mask.forEach(
    width: Int,
    height: Int,
    action: (index: Int, coverage: Int) -> Unit,
) {
    for (y in max(top, 0) until min(top + this.height, height)) {
        for (x in max(left, 0) until min(left + this.width, width)) {
            val coverage = at(x, y)
            if (coverage > 0) action(y * width + x, coverage)
        }
    }
}

/**
 * Gives each transparent pixel the colour of the opaque ones near it, so a fill still covers a layer that has grown or
 * whose edge falls between two pixels. False when none is opaque.
 */
internal fun Pixels.fillHoles(): Boolean {
    if (argb.none { it == 0 }) return true
    if (width <= 1 && height <= 1) return argb.any { it != 0 }
    val half = Pixels((width + 1) / 2, (height + 1) / 2)
    for (y in 0 until half.height) {
        for (x in 0 until half.width) {
            var red = 0
            var green = 0
            var blue = 0
            var count = 0
            for (v in y * 2 until min(y * 2 + 2, height)) {
                for (u in x * 2 until min(x * 2 + 2, width)) {
                    val pixel = this[u, v]
                    if (pixel == 0) continue
                    red += pixel shr 16 and FULL
                    green += pixel shr 8 and FULL
                    blue += pixel and FULL
                    count++
                }
            }
            if (count > 0) {
                half.argb[y * half.width + x] =
                    (FULL shl ALPHA_SHIFT) or (red / count shl 16) or (green / count shl 8) or (blue / count)
            }
        }
    }
    if (!half.fillHoles()) return false
    for (i in argb.indices) if (argb[i] == 0) argb[i] = half[i % width / 2, i / width / 2]
    return true
}

/**
 * Gives each transparent pixel the colour of its block of [size] on the grid from ([originX], [originY]), and one whose
 * block has none the colour [blocks] has there, which are pixels of the same size.
 */
internal fun Pixels.fillBlocks(
    blocks: Pixels,
    size: Float,
    originX: Float,
    originY: Float,
) {
    val colours = HashMap<Long, Int>()

    fun block(index: Int): Long = (cell(index / width, originY, size).toLong() shl Int.SIZE_BITS) + cell(index % width, originX, size)
    for (i in argb.indices) if (argb[i] != 0) colours[block(i)] = argb[i]
    for (i in argb.indices) if (argb[i] == 0) argb[i] = colours[block(i)] ?: blocks.argb[i]
}

/** The block of a layer that only pixelates, in image pixels, or null for any other. */
internal fun List<Paint>.blockSize(): Float? = if (all { it.style is RedactionStyle.Pixelate }) maxOf { it.effect } else null

private const val FULL = 255
private const val BITS = 8
private const val ALPHA_SHIFT = 24
