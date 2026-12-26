package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The cells of an HDR gain map of [columns] by [rows] over the whole of [document] that a visible layer reaches, row by
 * row. A gain map is a small copy of the picture, so these must not keep what they hold. A cell counts when a single
 * pixel under it is covered, and so do the [MARGIN] cells around it, which were averaged and compressed together with it.
 * What an added image or a text leaves clear does not count.
 */
internal suspend fun MaskRasterizer.gainMapCells(
    document: Document,
    columns: Int,
    rows: Int,
    pictures: LayerPictures,
): BooleanArray {
    val size = document.imageSize
    val across = CellSpans(size.width, columns)
    val down = CellSpans(size.height, rows)
    val cells = BooleanArray(columns * rows)

    fun mark(
        x: Int,
        y: Int,
    ) {
        for (row in down.first(y)..down.last(y)) {
            for (column in across.first(x)..across.last(x)) cells[row * columns + column] = true
        }
    }
    for (layer in document.layers) {
        if (layer.hidden) continue
        // At full size, since a mask as coarse as the cells leaves out those a layer covers less than half of
        val mask = rasterize(layer.shape, 1f, size.width, size.height) ?: continue
        val picture = layer.shape as? LayerShape.Framed
        for (band in mask.box.intersect(PixelRect.of(size)).bands()) {
            currentCoroutineContext().ensureActive()
            val colours = picture?.let { pictures.sampled(it, band, 0f, 0f, 1f, live = false) }
            for (y in band.top until band.bottom) {
                for (x in band.left until band.right) {
                    if (mask.at(x, y) == 0) continue
                    if (colours == null || colours.argb[band.indexOf(x, y)] ushr 24 != 0) mark(x, y)
                }
            }
        }
    }
    return cells.grown(columns, rows)
}

/** The cells, out of [cells] along a side of [pixels], that each pixel lies in. */
private class CellSpans(
    pixels: Int,
    cells: Int,
) {
    private val first = IntArray(pixels) { (it.toLong() * cells / pixels).toInt() }
    private val last = IntArray(pixels) { max(first[it], (((it + 1L) * cells - 1) / pixels).toInt()) }

    fun first(pixel: Int): Int = first[pixel]

    fun last(pixel: Int): Int = last[pixel]
}

private fun BooleanArray.grown(
    columns: Int,
    rows: Int,
): BooleanArray {
    val wide = BooleanArray(size)
    for (i in indices) {
        if (!this[i]) continue
        val row = i / columns
        for (column in max(0, i % columns - MARGIN)..min(columns - 1, i % columns + MARGIN)) wide[row * columns + column] = true
    }
    val grown = BooleanArray(size)
    for (i in indices) {
        if (!wide[i]) continue
        val column = i % columns
        for (row in max(0, i / columns - MARGIN)..min(rows - 1, i / columns + MARGIN)) grown[row * columns + column] = true
    }
    return grown
}

/**
 * The value from 0 to 1 a gain map holds where HDR shows the photo as bright as it is without. A screen adds
 * `mix(ln(min), ln(max), value ^ gamma)` to the logarithm of the photo's light, so that is where this comes to 0, or as
 * near to it as the map goes.
 */
internal fun plainGain(
    ratioMin: Float,
    ratioMax: Float,
    gamma: Float,
): Float {
    val low = ln(ratioMin)
    val high = ln(ratioMax)
    val plain = (-low / (high - low)).coerceIn(0f, 1f).pow(1f / gamma)
    return if (plain.isNaN()) 0f else plain + 0f
}

private const val MARGIN = 2
