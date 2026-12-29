package moe.nikableh.censorka.domain.render

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * The four redaction styles as pixel operations. Each works only inside a mask, blends by coverage times opacity and
 * samples only pixels the mask covers, so nothing outside a layer leaks into it. Blur and pixelate take a [Coverage],
 * which may be a group of layers drawn as one. The image is read and written in pieces of about a tile.
 */

/** Paints opaque [rgb] (0xRRGGBB) over the mask. */
fun fillSolid(
    image: PixelTarget,
    mask: Mask,
    rgb: Int,
    opacity: Float = 1f,
) {
    val colour = OPAQUE or (rgb and RGB)
    val box = mask.box.intersect(PixelRect(0, 0, image.width, image.height))
    for (top in box.top until box.bottom step FILL_TILE) {
        for (left in box.left until box.right step FILL_TILE) {
            val tile = PixelRect(left, top, FILL_TILE, FILL_TILE).intersect(box)
            val area = mask.coveredBox(tile)
            if (area.isEmpty) continue
            val pixels = image.read(area)
            for (y in area.top until area.bottom) {
                for (x in area.left until area.right) {
                    val coverage = mask.at(x, y)
                    if (coverage == 0) continue
                    val index = area.indexOf(x, y)
                    pixels.argb[index] = blend(pixels.argb[index], colour, coverage * opacity / 255f)
                }
            }
            image.write(area, pixels)
        }
    }
}

/** The per channel median of the pixels the mask covers. Null when it covers nothing. */
fun medianColour(
    pixels: Pixels,
    mask: Mask,
): Int? = MedianAccumulator().apply { add(pixels, mask) }.median()

/** [medianColour] over several pieces of one layer, such as tiles read one at a time from a large image. */
class MedianAccumulator {
    private val histograms = Array(CHANNELS) { IntArray(LEVELS) }
    private var count = 0

    fun add(
        pixels: Pixels,
        mask: Mask,
    ) {
        forEachCovered(pixels, mask) { index, _ ->
            val pixel = pixels.argb[index]
            for (channel in 0 until CHANNELS) histograms[channel][pixel.channel(channel)]++
            count++
        }
    }

    fun median(): Int? {
        if (count == 0) return null
        var result = 0
        for (channel in 0 until CHANNELS) {
            val middle = (count + 1) / 2
            var seen = 0
            var level = 0
            while (level < LEVELS) {
                seen += histograms[channel][level]
                if (seen >= middle) break
                level++
            }
            result = result or (level shl (channel * BITS))
        }
        return result
    }
}

/**
 * Averages covered pixels in square blocks and paints each block its average. The grid starts at ([originX],
 * [originY]), the image's origin, so blocks line up across layers and stay put when another layer moves.
 * A block at the edge of what [coverage] covers that is half a block wide or less joins the one next to it, so an edge
 * never shows a thin strip of nearly unchanged pixels. A block's size may be fractional, which keeps a downsampled
 * preview on the same grid as the full image. Blocks are worked out a tile of whole blocks at a time. Each strength
 * averages only what its own members cover, since blocks of two sizes line up nowhere.
 */
fun pixelate(
    image: PixelTarget,
    coverage: Coverage,
    originX: Float,
    originY: Float,
) {
    // Weakest first, so a stronger one reads nothing a weaker one wrote but edges and erased parts of its own
    for (block in coverage.effects.asReversed()) pixelateBlocks(image, coverage, block, originX, originY)
}

private fun pixelateBlocks(
    image: PixelTarget,
    coverage: Coverage,
    block: Float,
    originX: Float,
    originY: Float,
) {
    val size = max(block, 1f)
    val whole = PixelRect(0, 0, image.width, image.height)
    val own = coverage.of(block)
    val covered = own.coveredBox(whole) ?: return
    val boxes = own.boxes(whole)
    val columns = GridAxis(covered.left, covered.right, originX, size)
    val rows = GridAxis(covered.top, covered.bottom, originY, size)
    val step = max(1, (PIXELATE_TILE / size).toInt())
    for (row in 0 until rows.count step step) {
        val lastRow = min(row + step, rows.count)
        for (column in 0 until columns.count step step) {
            val lastColumn = min(column + step, columns.count)
            val left = columns.start(column)
            val top = rows.start(row)
            val rect = PixelRect(left, top, columns.start(lastColumn) - left, rows.start(lastRow) - top)
            if (boxes.none { !it.intersect(rect).isEmpty }) continue
            val tile = own.tile(rect)
            val shares = if (own === coverage) tile.shares else coverage.tile(rect).shares
            val at = shares.indexOfFirst { it.effect == block }
            if (at < 0) continue
            pixelateTile(image, tile, shares.subList(0, at + 1), rect, columns, rows, column, row, lastColumn - column)
        }
    }
}

/**
 * Pixelates [rect], which holds whole cells from [column] and [row] of the grid, [across] cells wide. The last of
 * [shares] is what this block size shows, and the others are the stronger ones, drawn over it later. One block can be as
 * large as the image, so the pixels are read in bands.
 */
private fun pixelateTile(
    image: PixelTarget,
    tile: CoverageTile,
    shares: List<CoverageShare>,
    rect: PixelRect,
    columns: GridAxis,
    rows: GridAxis,
    column: Int,
    row: Int,
    across: Int,
) {
    val covered = tile.coveredBox(rect)
    if (covered.isEmpty) return
    val down = rows.of(rect.bottom - 1) - row + 1
    val sums = LongArray(across * down * CHANNELS)
    val counts = IntArray(across * down)
    val bands = covered.bands()
    for (band in bands) {
        val pixels = image.read(band)
        for (y in band.top until band.bottom) {
            val cellRow = (rows.of(y) - row) * across
            for (x in band.left until band.right) {
                if (tile.at(x, y) == 0) continue
                val target = cellRow + columns.of(x) - column
                val pixel = pixels.argb[band.indexOf(x, y)]
                for (channel in 0 until CHANNELS) sums[target * CHANNELS + channel] += pixel.channel(channel).toLong()
                counts[target]++
            }
        }
    }
    for (band in bands) {
        val pixels = image.read(band)
        for (y in band.top until band.bottom) {
            val cellRow = (rows.of(y) - row) * across
            for (x in band.left until band.right) {
                if (tile.at(x, y) == 0) continue
                val amount = shares.amountUnder(x, y)
                if (amount == 0f) continue
                val target = cellRow + columns.of(x) - column
                val count = counts[target]
                var average = 0
                for (channel in 0 until CHANNELS) {
                    val level = ((sums[target * CHANNELS + channel] + count / 2) / count).toInt()
                    average = average or (level shl (channel * BITS))
                }
                val index = band.indexOf(x, y)
                pixels.argb[index] = blend(pixels.argb[index], average, amount)
            }
        }
        image.write(band, pixels)
    }
}

/** This cut across into pieces of at most [BAND] pixels, or of one row. */
internal fun PixelRect.bands(): List<PixelRect> {
    val rows = max(1, BAND / width)
    return (top until bottom step rows).map { PixelRect(left, it, width, min(rows, bottom - it)) }
}

/** Where ([x], [y]) of the image lies in the rows of a read of this area. */
internal fun PixelRect.indexOf(
    x: Int,
    y: Int,
): Int = (y - top) * width + x - left

/** What the last share has to draw so its own amount is left once the ones before it are drawn over it. */
private fun List<CoverageShare>.amountUnder(
    x: Int,
    y: Int,
): Float = last().amountUnder(subList(0, lastIndex), x, y)

/** What this share has to draw so its own amount is left once the [later] ones are drawn over it. */
private fun CoverageShare.amountUnder(
    later: List<CoverageShare>,
    x: Int,
    y: Int,
): Float {
    val amount = amount(x, y)
    if (later.isEmpty() || amount == 0f) return amount
    var over = 0f
    for (share in later) over += share.amount(x, y)
    return if (over >= 1f) 0f else min(1f, amount / (1f - over))
}

/**
 * The cells of a block grid of [size] from [origin] along one axis, over pixels [start] until [end]. A first or last
 * cell half a block wide or less counts as part of its neighbour.
 */
private class GridAxis(
    private val start: Int,
    private val end: Int,
    private val origin: Float,
    private val size: Float,
) {
    private val first: Int
    private val last: Int

    init {
        var low = cell(start, origin, size)
        var high = cell(end - 1, origin, size)
        var firstWidth = 0
        while (start + firstWidth < end && cell(start + firstWidth, origin, size) == low) firstWidth++
        if (high > low && firstWidth * 2 <= size) low++
        var lastWidth = 0
        while (end - 1 - lastWidth >= start && cell(end - 1 - lastWidth, origin, size) == high) lastWidth++
        if (high > low && lastWidth * 2 <= size) high--
        first = low
        last = high
    }

    val count: Int get() = last - first + 1

    fun of(position: Int): Int = cell(position, origin, size).coerceIn(first, last) - first

    /** The first pixel of cell [index], or the end for [count]. */
    fun start(index: Int): Int {
        if (index <= 0) return start
        if (index >= count) return end
        var position = ceil((first + index) * size + origin - 0.5f).toInt().coerceIn(start, end)
        while (position > start && of(position - 1) >= index) position--
        while (position < end && of(position) < index) position++
        return position
    }
}

/**
 * The pixels [pixelate] with a grid of [block] from ([originX], [originY]) reads to paint [area] of an image [width] by
 * [height] wholly covered: [area] grown to whole blocks. Pixelating only those gives [area] as the whole image would.
 */
fun pixelateSource(
    area: PixelRect,
    block: Float,
    originX: Float,
    originY: Float,
    width: Int,
    height: Int,
): PixelRect {
    val size = max(block, 1f)

    fun grow(
        start: Int,
        end: Int,
        origin: Float,
        limit: Int,
    ): Pair<Int, Int> {
        var from = start
        while (from > 0 && cell(from - 1, origin, size) == cell(start, origin, size)) from--
        var to = end
        while (to < limit && cell(to, origin, size) == cell(end - 1, origin, size)) to++
        return from to to
    }
    val clipped = area.intersect(PixelRect(0, 0, width, height))
    if (clipped.isEmpty) return clipped
    val (left, right) = grow(clipped.left, clipped.right, originX, width)
    val (top, bottom) = grow(clipped.top, clipped.bottom, originY, height)
    return PixelRect(left, top, right - left, bottom - top)
}

/**
 * The pixels [blur] of [sigma] reads to set [area] of an image [width] by [height] wholly covered: [area] grown by the
 * blur's reach. Blurring only those gives [area] as the whole image would, give or take one level from rounding.
 */
fun blurSource(
    area: PixelRect,
    sigma: Float,
    width: Int,
    height: Int,
): PixelRect = area.grownBy(blurReach(sigma)).intersect(PixelRect(0, 0, width, height))

internal fun PixelRect.grownBy(reach: Int) = PixelRect(left - reach, top - reach, width + reach * 2, height + reach * 2)

/** How far from a pixel the blur of [sigma] reads. */
internal fun blurReach(sigma: Float): Int =
    if (sigma <
        EXACT_GAUSS_BELOW
    ) {
        gaussKernel(sigma).size / 2
    } else {
        boxesForGauss(sigma).sumOf { it / 2 }
    }

/**
 * A Gaussian blur that samples only covered pixels: the blur of the masked image divided by the blur of the mask. Its
 * sigma at a pixel is the effect [coverage] gives there, and where a stronger one fades into a weaker one the pixel is a
 * mix of the two blurs. All strengths sample everything covered, as it was before any
 * of them, so strokes of nearly the same width show no line where they meet. Three box passes each way stand in for
 * the Gaussian, so the cost does not grow with sigma. A small sigma takes an exact kernel, since a preview scales
 * sigma down and boxes would show it blurrier than the export. Results are rounded to 8 bits per channel. The work
 * goes in the windows of [blurPlan], so its buffers follow the members' own boxes rather than the box round all of
 * them. A [coarse] blur works on the averages of cells of [blurCell] pixels a side and reads between them, which is
 * close and takes a fraction of the time. With a [budget] in bytes, the strengths whose windows would go over it are
 * an [AveragedBlur] instead, within 3 levels of the windows' result.
 */
fun blur(
    image: PixelTarget,
    coverage: Coverage,
    coarse: Boolean = false,
    budget: Long = Long.MAX_VALUE,
) {
    val area = PixelRect(0, 0, image.width, image.height)
    val strengths = coverage.effects.map { BlurStrength(it, coverage.of(it).boxes(area)) }
    val split = if (budget == Long.MAX_VALUE) 0 else blurSplit(strengths, budget).averaged
    // Every strength samples the image as it was before any of them. The averaged ones are drawn over the windows, weakest first
    val averaged = strengths.take(split).map { AveragedBlur(image, coverage, it) }
    val rest = strengths.drop(split)
    if (rest.isNotEmpty()) {
        var passes = rest.associate { it.sigma to BlurPass(it.sigma, if (coarse) blurCell(it.sigma) else 1) }
        val plan = blurPlan(rest.flatMap { it.boxes }, passes.values.maxOf { it.reach }, strengths.flatMap { it.boxes }.joint())
        if (plan.sumOf { it.size } > 1) {
            val sampled = coverage.sampledBy(rest.associate { it.sigma to passes.getValue(it.sigma).reach }, area)
            passes = passes.mapValues { (sigma, pass) -> BlurPass(sigma, pass.cell, sampled.getValue(sigma)) }
        }
        blurWindows(image, coverage, plan, passes, alone = split == 0)
    }
    averaged.asReversed().forEach { it.writeTo(image) }
}

/** Blurs the strengths of [passes] in the windows of [plan]. They are [alone] when they are all [coverage] has. */
private fun blurWindows(
    image: PixelTarget,
    coverage: Coverage,
    plan: List<List<BlurWindow>>,
    passes: Map<Float, BlurPass>,
    alone: Boolean,
) {
    val single = plan.singleOrNull()?.singleOrNull()
    if (single != null && alone) {
        blurWindow(image, coverage.blurTile(single.read, single.target), single, passes, inPlace = true).forEach { it.writeTo(image) }
        return
    }
    // A window reads up to its reach into the row above, so a row is written once the row below it is worked out
    var held = emptyList<BlurredPixels>()
    for (row in plan) {
        val blurred = row.flatMap { blurWindow(image, coverage.blurTile(it.read, it.target), it, passes, inPlace = false) }
        held.forEach { it.writeTo(image) }
        held = blurred
    }
    held.forEach { it.writeTo(image) }
}

/**
 * Where [blur] works, in rows from the top: square targets of at least [BLUR_TILE] pixels a side over the box round
 * [boxes] that reach any of them, each read with [reach] round it inside [within], the box round all the blur samples.
 * A target is at least twice [reach], so a window reads into the row above only. When a window would be nearly the
 * whole box anyway, the box is one window.
 */
internal fun blurPlan(
    boxes: List<PixelRect>,
    reach: Int,
    within: PixelRect = boxes.joint(),
): List<List<BlurWindow>> {
    val box = boxes.joint()
    if (box.isEmpty) return emptyList()
    val side = max(BLUR_TILE, reach * 2)
    val rows =
        (box.top until box.bottom step side).map { top ->
            (box.left until box.right step side).mapNotNull { left ->
                val target = PixelRect(left, top, min(side, box.right - left), min(side, box.bottom - top))
                if (boxes.none { !it.intersect(target).isEmpty }) return@mapNotNull null
                BlurWindow(target, target.grownBy(reach).intersect(within))
            }
        }
    val largest = rows.flatten().maxOf { it.read.area }
    val whole = BlurWindow(box, box.grownBy(reach).intersect(within))
    return if (whole.read.area <= largest * 2) listOf(listOf(whole)) else rows.filter { it.isNotEmpty() }
}

internal fun List<PixelRect>.joint(): PixelRect = fold(PixelRect(0, 0, 0, 0), PixelRect::union)

/**
 * About the most bytes [blur] holds at once in the windows of [plan] for [strengths], strongest first: one window, and
 * the new colours of two rows of targets, since a row waits for the one below it. A pixel that a strength fades into has
 * a new colour for each of the two. The masks of the members are not in it.
 */
internal fun blurBytes(
    plan: List<List<BlurWindow>>,
    strengths: List<BlurStrength>,
): Long {
    val windows = plan.flatten()
    if (windows.isEmpty()) return 0
    val reached = strengths.map { it.boxes.joint().grownBy(blurFade(it.sigma)) }

    fun pixels(target: PixelRect): Long {
        var covered = 0L
        var faded = 0L
        for (i in strengths.indices.reversed()) {
            faded += min(covered, reached[i].intersect(target).area)
            covered = min(target.area, covered + strengths[i].boxes.sumOf { it.intersect(target).area })
        }
        return covered + faded
    }
    val rows = plan.map { row -> row.sumOf { pixels(it.target) } }
    val held = if (windows.size == 1) 0 else rows.zipWithNext(Long::plus).maxOrNull() ?: rows.single()
    return windows.maxOf { it.read.area } * WINDOW_BYTES + held * HELD_BYTES
}

/** One strength of a blur, and the boxes of the members that take it. */
internal class BlurStrength(
    val sigma: Float,
    val boxes: List<PixelRect>,
)

/** The first [averaged] strengths of a blur are each an [AveragedBlur], and the others work in windows. Together they hold about [bytes]. */
internal class BlurSplit(
    val averaged: Int,
    val bytes: Long,
)

/**
 * How [blur] stays within [budget] bytes: the fewest of [strengths], strongest first, that have to be averaged. When
 * nothing fits, what holds the least. Averaging a weak strength saves nothing, since its cells are about as many as
 * the pixels.
 */
internal fun blurSplit(
    strengths: List<BlurStrength>,
    budget: Long,
): BlurSplit {
    val within = strengths.flatMap { it.boxes }.joint()
    val splits =
        (0..strengths.size).asSequence().map { averaged ->
            val rest = strengths.drop(averaged)
            val boxes = rest.flatMap { it.boxes }
            val windows = if (rest.isEmpty()) 0 else blurBytes(blurPlan(boxes, rest.maxOf { blurReach(it.sigma) }, within), rest)
            val band = if (averaged == 0) 0 else min(within.area, BAND.toLong()) * BAND_BYTES
            BlurSplit(averaged, strengths.take(averaged).sumOf { averagedBytes(it.sigma, within) } + max(windows, band))
        }
    return splits.firstOrNull { it.bytes <= budget } ?: splits.minBy { it.bytes }
}

private fun averagedBytes(
    sigma: Float,
    within: PixelRect,
): Long {
    val cell = blurCell(sigma, AVERAGED_CELLS_PER_SIGMA)
    return (within.width / cell + 1L) * (within.height / cell + 1L) * (CHANNELS + 1) * Float.SIZE_BYTES
}

/** [blur] sets [target] from the pixels of [read]. */
internal data class BlurWindow(
    val target: PixelRect,
    val read: PixelRect,
)

/** The largest cell that keeps [blur] of [sigma] close: a Gaussian stops showing its sampling at about 4 cells a sigma. */
internal fun blurCell(
    sigma: Float,
    cellsPerSigma: Float = CELLS_PER_SIGMA,
): Int {
    var cell = 1
    while (cell * 2 * cellsPerSigma <= sigma) cell *= 2
    return cell
}

/**
 * One strength of a blur, worked on cells of [cell] pixels a side. What a box pass spreads past the edge of its buffer is
 * lost to the next one, so windows cut to different boxes show a line where they meet. Where there are several, all are
 * cut to [sampled] instead of to what each covers.
 */
private class BlurPass(
    sigma: Float,
    val cell: Int,
    val sampled: PixelRect? = null,
) {
    private val inCells = sigma / cell
    private val kernel = if (inCells < EXACT_GAUSS_BELOW) gaussKernel(inCells) else null
    private val boxes = boxesForGauss(inCells)

    /** Cells next to the ones a pixel lies between still count, so it reads that much further. */
    val reach: Int = blurReach(sigma) + (cell - 1) * 2

    fun smooth(
        data: FloatArray,
        width: Int,
        height: Int,
    ) = if (kernel != null) blurKernel(data, width, height, kernel) else blurBoxes(data, width, height, boxes)
}

/**
 * For each strength of [reaches], the box of the covered pixels within its reach of those it shows in, which is what one
 * window over them all reads.
 */
private fun Coverage.sampledBy(
    reaches: Map<Float, Int>,
    image: PixelRect,
): Map<Float, PixelRect> {
    val shown = reaches.mapValuesTo(HashMap()) { PixelRect(0, 0, 0, 0) }
    for (band in reaches.keys
        .map { blurBox(it, image) }
        .joint()
        .takeUnless { it.isEmpty }
        ?.bands()
        .orEmpty()) {
        for (share in blurTile(band).shares) {
            shown[share.effect] = (shown[share.effect] ?: continue).union(share.coveredBox(band))
        }
    }
    // A member under stronger ones shows nowhere
    return shown.mapValues { (sigma, box) -> if (box.isEmpty) box else coveredBox(box.grownBy(reaches.getValue(sigma))) ?: box }
}

/**
 * One [strength] of a blur over all [coverage] samples, held as the averages of cells and not as pixels, so a blur of
 * most of a 50 MP photo takes a few MB and not hundreds. Its cells are a quarter of a [coarse][blur] blur's a side. It
 * reads [image] when it is made, a band at a time.
 */
private class AveragedBlur(
    image: PixelTarget,
    private val coverage: Coverage,
    private val strength: BlurStrength,
) {
    private val cell = blurCell(strength.sigma, AVERAGED_CELLS_PER_SIGMA)
    private val pass = BlurPass(strength.sigma, cell)
    private val whole = PixelRect(0, 0, image.width, image.height)
    private val covered = coverage.sampledBy(mapOf(strength.sigma to pass.reach), whole).getValue(strength.sigma).intersect(whole)
    private val grid = CellGrid(covered, cell)
    private val weight = grid.values()
    private val values = Array(CHANNELS) { grid.values() }
    private var opaque = true

    init {
        if (!covered.isEmpty) {
            for (band in covered.bands()) add(image.read(band), coverage.tile(band), band)
            pass.smooth(weight, grid.width, grid.height)
            // A blur of opaque pixels stays opaque
            for (channel in 0 until if (opaque) ALPHA else CHANNELS) pass.smooth(values[channel], grid.width, grid.height)
        }
    }

    private fun add(
        pixels: Pixels,
        tile: CoverageTile,
        band: PixelRect,
    ) {
        grid.add(weight, tile, band, band) { 1 }
        for (channel in 0 until CHANNELS) grid.add(values[channel], tile, band, band) { pixels.argb[it].channel(channel) }
        if (opaque) opaque = tile.coversOpaque(band, pixels, band)
    }

    /** Blurs the pixels this strength shows in, for the stronger ones to be drawn over. */
    fun writeTo(image: PixelTarget) {
        val shown = coverage.blurBox(strength.sigma, whole)
        if (shown.isEmpty) return
        for (band in shown.bands()) {
            val shares = coverage.blurTile(band).shares
            val share = shares.firstOrNull { it.effect == strength.sigma } ?: continue
            val stronger = shares.takeWhile { it !== share }
            val target = share.coveredBox(band)
            if (target.isEmpty) continue
            val pixels = image.read(target)
            val between = CellSample(grid, target)
            val amounts = ShareRow(share, stronger, target)
            for (y in target.top until target.bottom) {
                amounts.moveTo(y)
                between.moveTo(y)
                val row = (y - target.top) * target.width
                for (i in 0 until target.width) {
                    val amount = amounts.amount[i]
                    if (amount == 0f) continue
                    val total = between.of(weight, i)
                    if (total <= 0f) continue
                    var argb = pixels.argb[row + i]
                    for (channel in 0 until if (opaque) ALPHA else CHANNELS) {
                        val blurred = (between.of(values[channel], i) / total).rounded().coerceIn(0, LEVELS - 1)
                        argb = argb.withChannel(channel, argb.channel(channel).mixed(blurred, amount))
                    }
                    pixels.argb[row + i] = argb
                }
            }
            image.write(target, pixels)
        }
    }
}

/** How much of [share] each pixel of a row of [area] has to draw, so its own amount is left once the [later] ones are drawn over it. */
private class ShareRow(
    private val share: CoverageShare,
    private val later: List<CoverageShare>,
    private val area: PixelRect,
) {
    val amount = FloatArray(area.width)

    fun moveTo(y: Int) {
        share.amounts(y, area.left, amount, area.width)
        if (later.isEmpty()) return
        for (i in amount.indices) if (amount[i] != 0f) amount[i] = share.amountUnder(later, area.left + i, y)
    }

    /** Where in the rows of [area] the pixels lie that draw any of it. */
    fun indexes(): IntArray {
        var indexes = IntArray(area.width)
        var count = 0
        for (y in area.top until area.bottom) {
            moveTo(y)
            if (count + area.width > indexes.size) indexes = indexes.copyOf(max(indexes.size * 2, count + area.width))
            val row = (y - area.top) * area.width
            for (i in amount.indices) if (amount[i] > 0f) indexes[count++] = row + i
        }
        return indexes.copyOf(count)
    }
}

/** The nearest level to this one, which is not negative. */
internal fun Float.rounded(): Int = (this + 0.5).toInt()

private fun Int.mixed(
    over: Int,
    amount: Float,
): Int = if (amount >= 1f) over else (this + (over - this) * amount).rounded()

/** New colours for the pixels at [indexes] of [area]. With [before], the colours they were made from, they add to what is there. */
private class BlurredPixels(
    val area: PixelRect,
    val indexes: IntArray,
    val argb: IntArray,
    val before: IntArray?,
) {
    fun writeTo(image: PixelTarget) {
        val pixels = image.read(area)
        for (i in indexes.indices) {
            val at = indexes[i]
            pixels.argb[at] = if (before == null) argb[i] else pixels.argb[at].plusChange(before[i], argb[i])
        }
        image.write(area, pixels)
    }
}

private fun Int.plusChange(
    from: Int,
    to: Int,
): Int {
    if (this == from) return to
    var result = 0
    for (channel in 0 until CHANNELS) {
        val level = (channel(channel) + to.channel(channel) - from.channel(channel)).coerceIn(0, LEVELS - 1)
        result = result or (level shl (channel * BITS))
    }
    return result
}

/**
 * Blurs what each strength of [passes] shows in [window], in the order to write it. With [inPlace] the strongest one is written as
 * it goes, once nothing else reads those pixels any more, which only a window no other reads may do. That one is often a
 * large area, and the others the strokes it touches.
 */
private fun blurWindow(
    image: PixelTarget,
    tile: CoverageTile,
    window: BlurWindow,
    passes: Map<Float, BlurPass>,
    inPlace: Boolean,
): List<BlurredPixels> {
    val covered = tile.coveredBox(window.read)
    if (covered.isEmpty) return emptyList()
    val pixels = image.read(covered)
    val averaged = tile.shares.filter { it.effect !in passes }
    val blurred =
        tile.shares.indices
            .reversed()
            .mapNotNull { i ->
                val share = tile.shares[i]
                val pass = passes[share.effect] ?: return@mapNotNull null
                blurShare(
                    pixels,
                    covered,
                    tile,
                    share,
                    averaged,
                    window,
                    pass,
                    strongest = i == 0,
                    inPlace = inPlace && i == 0,
                )
            }.asReversed()
    if (inPlace) image.write(covered, pixels)
    return blurred
}

/**
 * Blurs the pixels of [window] that [share] shows in, or null when it shows in none or was written in place. [pixels]
 * are the ones of [covered], all the window reads. Only the box round those the share shows in, and what the blur reaches
 * round it, is worked on. The [later] shares are drawn over it.
 */
private fun blurShare(
    pixels: Pixels,
    covered: PixelRect,
    tile: CoverageTile,
    share: CoverageShare,
    later: List<CoverageShare>,
    window: BlurWindow,
    pass: BlurPass,
    strongest: Boolean,
    inPlace: Boolean,
): BlurredPixels? {
    val target = share.coveredBox(window.target)
    if (target.isEmpty) return null
    val reach = pass.reach
    val near = target.grownBy(reach).intersect(window.read)
    val read = pass.sampled?.intersect(near) ?: tile.coveredBox(near)
    val grid = CellGrid(read, pass.cell)
    val opaque = tile.coversOpaque(read, pixels, covered)
    val weight = grid.values()
    grid.add(weight, tile, read, covered) { 1 }
    pass.smooth(weight, grid.width, grid.height)
    // Held apart from the image until every window and strength that reads these pixels is done, unless none other does
    val amounts = ShareRow(share, later, target)
    val indexes = if (inPlace) null else amounts.indexes()
    val argb = if (indexes == null) pixels.argb else pixels.cut(target, covered.left, covered.top).argb.at(indexes)
    val before = if (strongest || indexes == null) null else argb.copyOf()
    val between = CellSample(grid, target)
    val values = grid.values()
    // A blur of opaque pixels stays opaque
    for (channel in 0 until if (opaque) ALPHA else CHANNELS) {
        values.fill(0f)
        val shift = channel * BITS
        grid.add(values, tile, read, covered) { (pixels.argb[it] ushr shift) and 0xFF }
        pass.smooth(values, grid.width, grid.height)
        var next = 0
        for (y in target.top until target.bottom) {
            amounts.moveTo(y)
            between.moveTo(y)
            val row = covered.indexOf(target.left, y)
            for (i in 0 until target.width) {
                val amount = amounts.amount[i]
                if (amount == 0f) continue
                val slot = if (indexes == null) row + i else next++
                val total = between.of(weight, i)
                if (total <= 0f) continue
                val source = argb[slot].channel(channel)
                val blurred = (between.of(values, i) / total).rounded().coerceIn(0, LEVELS - 1)
                argb[slot] = argb[slot].withChannel(channel, source.mixed(blurred, amount))
            }
        }
    }
    return indexes?.let { BlurredPixels(target, it, argb, before) }
}

private fun IntArray.at(indexes: IntArray): IntArray = IntArray(indexes.size) { this[indexes[it]] }

/** The cells of [cell] pixels a side that [read] lies in. They line up across windows, so two windows read the same ones. */
private class CellGrid(
    read: PixelRect,
    val cell: Int,
) {
    val left = read.left / cell
    val top = read.top / cell
    val width = if (read.isEmpty) 0 else (read.right - 1) / cell - left + 1
    val height = if (read.isEmpty) 0 else (read.bottom - 1) / cell - top + 1

    fun values() = FloatArray(width * height)

    /** Adds the [level] of each pixel of [area] that [tile] covers to its cell in [values]. It gets the pixel's place in the rows of [pixels]. */
    inline fun add(
        values: FloatArray,
        tile: CoverageTile,
        area: PixelRect,
        pixels: PixelRect,
        level: (index: Int) -> Int,
    ) {
        val painted = tile.painted
        for (y in area.top until area.bottom) {
            val row = (y / cell - top) * width - left
            val own = (y - painted.top) * painted.width - painted.left
            val at = pixels.indexOf(0, y)
            var x = area.left
            while (x < area.right) {
                val column = x / cell
                val end = min(area.right, (column + 1) * cell)
                var sum = 0
                while (x < end) {
                    if (painted.coverage[own + x].toInt() != 0) sum += level(at + x)
                    x++
                }
                values[row + column] += sum.toFloat()
            }
        }
    }
}

/** Whether every pixel of [area] that this covers is opaque in [pixels], the ones of [read]. */
private fun CoverageTile.coversOpaque(
    area: PixelRect,
    pixels: Pixels,
    read: PixelRect,
): Boolean {
    for (y in area.top until area.bottom) {
        val own = (y - painted.top) * painted.width - painted.left
        val at = read.indexOf(0, y)
        for (x in area.left until area.right) {
            if (painted.coverage[own + x].toInt() != 0 && pixels.argb[at + x] ushr (ALPHA * BITS) != LEVELS - 1) return false
        }
    }
    return true
}

/** The values of [grid] at the pixels of [area], a row at a time, read between the cells round each unless a cell is a pixel. */
private class CellSample(
    private val grid: CellGrid,
    private val area: PixelRect,
) {
    private val single = grid.cell == 1
    private val before = IntArray(if (single) 0 else area.width)
    private val after = IntArray(before.size)
    private val across = FloatArray(before.size)
    private var upper = 0
    private var lower = 0
    private var down = 0f

    init {
        for (i in before.indices) {
            // Cell centres lie at halves
            val x = (area.left + i + 0.5f) / grid.cell - grid.left - 0.5f
            val column = floor(x).toInt()
            before[i] = column.coerceIn(0, grid.width - 1)
            after[i] = (column + 1).coerceIn(0, grid.width - 1)
            across[i] = x - column
        }
    }

    /** The row that [of] reads. */
    fun moveTo(y: Int) {
        if (single) {
            upper = (y - grid.top) * grid.width + area.left - grid.left
            return
        }
        val at = (y + 0.5f) / grid.cell - grid.top - 0.5f
        val row = floor(at).toInt()
        upper = row.coerceIn(0, grid.height - 1) * grid.width
        lower = (row + 1).coerceIn(0, grid.height - 1) * grid.width
        down = at - row
    }

    /** The value at pixel [i] of the row. */
    fun of(
        values: FloatArray,
        i: Int,
    ): Float {
        if (single) return values[upper + i]
        val a = values[upper + before[i]]
        val c = values[lower + before[i]]
        val above = a + (values[upper + after[i]] - a) * across[i]
        val below = c + (values[lower + after[i]] - c) * across[i]
        return above + (below - above) * down
    }
}

/** Odd box widths whose three passes approximate a Gaussian of [sigma], after Kovesi's "Fast almost-Gaussian filtering". */
internal fun boxesForGauss(sigma: Float): IntArray {
    if (sigma <= 0f) return intArrayOf(1, 1, 1)
    val passes = BOX_PASSES
    val variance = 12.0 * sigma * sigma
    var lower = floor(sqrt(variance / passes + 1)).toInt()
    if (lower % 2 == 0) lower--
    lower = max(lower, 1)
    val upper = lower + 2
    val lowerCount = ((variance - passes * lower * lower - 4.0 * passes * lower - 3.0 * passes) / (-4.0 * lower - 4.0)).roundToInt()
    val boxes = IntArray(passes) { if (it < lowerCount) lower else upper }
    // Rounding can leave the passes a little short of the asked variance, which would blur less than asked
    var index = 0
    while (boxes.sumOf { (it * it - 1) / 12.0 } < sigma.toDouble() * sigma && index < passes) boxes[index++] = upper
    return boxes
}

private fun blurBoxes(
    data: FloatArray,
    width: Int,
    height: Int,
    boxes: IntArray,
) {
    // Zeros on both sides, so a sum runs past the edges like anywhere else
    val stride = width + boxes.max() + 1
    val lines = FloatArray(LINES * stride)
    val held = FloatArray(width * (min(boxes.max() / 2, height) + 1))
    val sums = DoubleArray(width)
    for (box in boxes) {
        val radius = box / 2
        lines.fill(0f)
        val together = height / LINES * LINES
        for (y in 0 until together step LINES) boxLines(data, y * width, width, radius, lines, stride)
        for (y in together until height) boxLine(data, y * width, width, radius, lines)
        boxColumns(data, width, height, radius, held, sums)
    }
}

/** A sampled, normalised Gaussian of [sigma] reaching 3 sigma each way. */
internal fun gaussKernel(sigma: Float): FloatArray {
    if (sigma <= 0f) return floatArrayOf(1f)
    val radius = ceil(GAUSS_REACH * sigma).toInt()
    val weights = FloatArray(2 * radius + 1) { exp(-((it - radius) * (it - radius)) / (2.0 * sigma * sigma)).toFloat() }
    val total = weights.sum()
    return FloatArray(weights.size) { weights[it] / total }
}

private fun blurKernel(
    data: FloatArray,
    width: Int,
    height: Int,
    kernel: FloatArray,
) {
    val line = FloatArray(width)
    for (y in 0 until height) kernelLine(data, y * width, width, kernel, line)
    kernelColumns(data, width, height, kernel)
}

/** One row through [kernel]. Outside the area counts as zero, as in [boxLine]. */
private fun kernelLine(
    data: FloatArray,
    start: Int,
    length: Int,
    kernel: FloatArray,
    line: FloatArray,
) {
    data.copyInto(line, 0, start, start + length)
    val radius = kernel.size / 2
    for (i in 0 until length) {
        var sum = 0f
        for (k in max(0, radius - i) until min(kernel.size, length - i + radius)) sum += kernel[k] * line[i + k - radius]
        data[start + i] = sum
    }
}

/** Every column through [kernel], a row at a time, since steps down a column miss the cache. */
private fun kernelColumns(
    data: FloatArray,
    width: Int,
    height: Int,
    kernel: FloatArray,
) {
    val radius = kernel.size / 2
    // The rows above keep what they held before they were written
    val rows = radius + 1
    val held = FloatArray(width * rows)
    val line = FloatArray(width)
    for (y in 0 until height) {
        data.copyInto(held, y % rows * width, y * width, (y + 1) * width)
        line.fill(0f)
        for (k in max(0, radius - y) until min(kernel.size, height - y + radius)) {
            val row = y + k - radius
            val from = if (row <= y) held else data
            val start = if (row <= y) row % rows * width else row * width
            val share = kernel[k]
            for (x in 0 until width) line[x] += share * from[start + x]
        }
        line.copyInto(data, y * width)
    }
}

/**
 * A running sum box filter over one row. Outside the area counts as zero, which matches an uncovered pixel. [line] has
 * room for the row and the box.
 */
private fun boxLine(
    data: FloatArray,
    start: Int,
    length: Int,
    radius: Int,
    line: FloatArray,
) {
    data.copyInto(line, radius, start, start + length)
    line.fill(0f, radius + length, 2 * radius + 1 + length)
    val scale = 1.0 / (2 * radius + 1)
    val entering = 2 * radius + 1
    var sum = 0.0
    for (i in radius until entering) sum += line[i]
    for (i in 0 until length) {
        data[start + i] = (sum * scale).toFloat()
        sum += line[i + entering]
        sum -= line[i]
    }
}

/**
 * [boxLine] over [LINES] rows at once. Each step of a running sum waits for the one before it, and the processor adds to
 * the other sums meanwhile. [lines] has [stride] places for each row.
 */
private fun boxLines(
    data: FloatArray,
    start: Int,
    length: Int,
    radius: Int,
    lines: FloatArray,
    stride: Int,
) {
    for (row in 0 until LINES) data.copyInto(lines, row * stride + radius, start + row * length, start + (row + 1) * length)
    val scale = 1.0 / (2 * radius + 1)
    val entering = 2 * radius + 1
    var a = 0.0
    var b = 0.0
    var c = 0.0
    var d = 0.0
    for (i in radius until entering) {
        a += lines[i]
        b += lines[stride + i]
        c += lines[2 * stride + i]
        d += lines[3 * stride + i]
    }
    for (i in 0 until length) {
        data[start + i] = (a * scale).toFloat()
        data[start + length + i] = (b * scale).toFloat()
        data[start + 2 * length + i] = (c * scale).toFloat()
        data[start + 3 * length + i] = (d * scale).toFloat()
        a += lines[i + entering]
        a -= lines[i]
        b += lines[stride + i + entering]
        b -= lines[stride + i]
        c += lines[2 * stride + i + entering]
        c -= lines[2 * stride + i]
        d += lines[3 * stride + i + entering]
        d -= lines[3 * stride + i]
    }
}

/**
 * [boxLine] down every column, a row at a time, since steps down a column miss the cache. [held] has room for the rows
 * above that the sum still counts, as they were before they were written.
 */
private fun boxColumns(
    data: FloatArray,
    width: Int,
    height: Int,
    radius: Int,
    held: FloatArray,
    sums: DoubleArray,
) {
    val rows = min(radius, height) + 1
    val scale = 1.0 / (2 * radius + 1)
    sums.fill(0.0)
    for (y in 0..min(radius, height - 1)) for (x in 0 until width) sums[x] += data[y * width + x]
    for (y in 0 until height) {
        val to = y * width
        data.copyInto(held, y % rows * width, to, to + width)
        for (x in 0 until width) data[to + x] = (sums[x] * scale).toFloat()
        val entering = (y + radius + 1) * width
        if (y + radius + 1 < height) for (x in 0 until width) sums[x] += data[entering + x]
        val leaving = if (y >= radius) (y - radius) % rows * width else -1
        if (leaving >= 0) for (x in 0 until width) sums[x] -= held[leaving + x]
    }
}

private class Area(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

internal fun PixelRect.contains(
    x: Int,
    y: Int,
): Boolean = x in left until right && y in top until bottom

private fun Mask.clippedTo(pixels: Pixels): Area? {
    val area = Area(max(left, 0), max(top, 0), min(left + width, pixels.width), min(top + height, pixels.height))
    return if (area.left < area.right && area.top < area.bottom) area else null
}

private inline fun forEachCovered(
    pixels: Pixels,
    mask: Mask,
    action: (index: Int, coverage: Int) -> Unit,
) {
    val area = mask.clippedTo(pixels) ?: return
    for (y in area.top until area.bottom) {
        for (x in area.left until area.right) {
            val coverage = mask.at(x, y)
            if (coverage > 0) action(y * pixels.width + x, coverage)
        }
    }
}

/** The cell index of pixel [position] in a grid from [origin], measured at the pixel's centre. */
internal fun cell(
    position: Int,
    origin: Float,
    size: Float,
): Int = floor((position + 0.5f - origin) / size).toInt()

internal fun blend(
    under: Int,
    over: Int,
    amount: Float,
): Int {
    if (amount >= 1f) return over
    var result = 0
    for (channel in 0 until CHANNELS) {
        val a = under.channel(channel)
        val b = over.channel(channel)
        result = result or ((a + (b - a) * amount).roundToInt().coerceIn(0, LEVELS - 1) shl (channel * BITS))
    }
    return result
}

/** Channel 0 is blue and 3 is alpha, in 0xAARRGGBB. */
private fun Int.channel(channel: Int): Int = (this ushr (channel * BITS)) and 0xFF

private fun Int.withChannel(
    channel: Int,
    level: Int,
): Int = (this and (0xFF shl (channel * BITS)).inv()) or (level shl (channel * BITS))

private const val CHANNELS = 4
private const val ALPHA = 3
private const val BITS = 8
private const val LEVELS = 256
private const val BOX_PASSES = 3

/** The rows [boxLines] takes at once. */
private const val LINES = 4

/**
 * Below this sigma whole pixel boxes overshoot the variance by more than 1.2 times, up to 2.7 times at 0.5 px, so an
 * exact kernel blurs instead. Its radius stays at 11 pixels, so the cost stays small.
 */
internal const val EXACT_GAUSS_BELOW = 3.5f

/** The smallest side of a blur window's target, and about the side of a pixelate tile, in pixels. */
internal const val BLUR_TILE = 512
private const val PIXELATE_TILE = 512f

/** The side of a piece [fillSolid] reads. 1 MB of ARGB. */
private const val FILL_TILE = 512

/** 4 MB of ARGB, so a tile of blocks up to [PIXELATE_TILE] is one band. */
private const val BAND = 1024 * 1024
private const val CELLS_PER_SIGMA = 4f

/** Fine enough that the result is within 3 levels of a blur of the pixels. */
private const val AVERAGED_CELLS_PER_SIGMA = 16f

/** A pixel of a window: its colour, two floats, and its union coverage and opacity. */
private const val WINDOW_BYTES = 14L

/** A pixel that waits to be written: its place, its new colour and the one it was made from. */
private const val HELD_BYTES = 12L

/** A pixel of a band: its colour, and its union coverage and opacity. */
private const val BAND_BYTES = 6L

/**
 * What a blur may hold when an export ran out of memory without a limit. It leaves room on a 192 MB heap for the app and
 * for masks of a byte a pixel over a 50 MP photo.
 */
internal const val TIGHT_BLUR_MEMORY = 48L * 1024 * 1024
private const val GAUSS_REACH = 3f
private const val OPAQUE = -0x1000000
private const val RGB = 0xFFFFFF
