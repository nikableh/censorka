package moe.nikableh.censorka.data.export

import moe.nikableh.censorka.domain.export.pixels
import moe.nikableh.censorka.domain.export.scaledBy
import moe.nikableh.censorka.domain.geometry.ImageSize
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Writes the largest size up to [largest] whose file has no more than [limit] bytes, or one close to it, since each try is
 * a whole encode. [encode] writes every try over the one before, so the file of the last one is the result.
 *
 * It shrinks the image until the file fits, then grows it again a few times if that went far under the limit.
 */
internal suspend fun encodeWithin(
    limit: Long,
    largest: ImageSize,
    encode: suspend (ImageSize) -> Encoded,
): Encoded {
    var size = largest
    var over: Try? = null
    var fitting: Try
    var tries = 0
    while (true) {
        val made = encode(size)
        if (made !is Encoded.File) return made
        val tried = Try(size, made)
        if (made.bytes <= limit) {
            fitting = tried
            break
        }
        if (size.pixels == 1L) return Encoded.Failed(ExportFailure.OverFileLimit)
        tries++
        val atMost = if (tries < SMALL_STEPS) SMALL_STEP else LARGE_STEP
        size = tried.shrunk(limit, power = over?.let { powerBetween(it, tried) } ?: USUAL_POWER, atMost = atMost)
        over = tried
    }
    var tooLarge = over ?: return fitting.file
    var last = fitting
    for (refinement in 1..MAX_REFINEMENTS) {
        if (fitting.file.bytes >= limit * CLOSE) break
        val next = fitting.size.scaledBy(sqrt(part(limit, fitting, powerBetween(fitting, tooLarge) ?: USUAL_POWER)))
        if (next.pixels <= fitting.size.pixels || next.pixels >= tooLarge.size.pixels) break
        val made = encode(next)
        if (made !is Encoded.File) return made
        last = Try(next, made)
        if (made.bytes <= limit) fitting = last else tooLarge = last
    }
    return if (last === fitting) fitting.file else encode(fitting.size)
}

private class Try(
    val size: ImageSize,
    val file: Encoded.File,
) {
    /** A smaller size to try next, with [atMost] of the pixels and at least one pixel less on a side. */
    fun shrunk(
        limit: Long,
        power: Double,
        atMost: Double,
    ): ImageSize {
        val scaled = size.scaledBy(sqrt(minOf(part(limit, this, power), atMost)))
        if (scaled.pixels < size.pixels) return scaled
        return if (size.width > size.height) size.copy(width = size.width - 1) else size.copy(height = size.height - 1)
    }
}

/** The part of the pixels of [from] whose file would be a little under [limit], so that a guess slightly off still fits. */
private fun part(
    limit: Long,
    from: Try,
    power: Double,
): Double = (limit * AIM / from.file.bytes).pow(1 / power)

/**
 * A file grows with about a fixed power of its pixels, which differs by image and format. Null when the two sizes are too
 * alike to tell.
 */
private fun powerBetween(
    a: Try,
    b: Try,
): Double? {
    val pixels = ln(a.size.pixels.toDouble() / b.size.pixels)
    if (pixels == 0.0) return null
    return (ln(a.file.bytes.toDouble() / b.file.bytes) / pixels).coerceIn(LEAST_POWER, MOST_POWER)
}

private const val USUAL_POWER = 0.9
private const val LEAST_POWER = 0.3
private const val MOST_POWER = 1.2
private const val AIM = 0.96

/** The part of the limit a file has to fill to count as close. */
private const val CLOSE = 0.88
private const val MAX_REFINEMENTS = 2

/** The most pixels a try keeps of the one before. After a few it drops faster, so the search always ends. */
private const val SMALL_STEP = 0.9
private const val LARGE_STEP = 0.4
private const val SMALL_STEPS = 6
