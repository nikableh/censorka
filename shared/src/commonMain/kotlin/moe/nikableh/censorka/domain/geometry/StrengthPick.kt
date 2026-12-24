package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.styleRuns

/**
 * The blur or pixelate that shows at [point], with the strength its mark was drawn at, or null when none does. The
 * topmost mark there decides, so a solid stroke over a blur hides it. A finger that lands on no mark takes the topmost
 * one within [slop]. Both are in source pixels.
 */
fun strengthAt(
    document: Document,
    point: Point,
    slop: Float,
): RedactionStyle? {
    val shown = outputSize(document.imageSize, document.transform)
    val (x, y) = sourceToOutput(point, document.imageSize, document.transform)
    if (x !in 0f..shown.width.toFloat() || y !in 0f..shown.height.toFloat()) return null
    val marks = document.visibleMarks()
    val mark = marks.lastOrNull { (_, shape) -> shape.isHit(point, 0f) } ?: marks.lastOrNull { (_, shape) -> shape.isHit(point, slop) }
    return mark?.first?.takeIf { it.hasStrength }
}

/**
 * True when some blur or pixelate is left on the image as shown, after its erases and the crop. One under another mark
 * counts, even when that covers all of it.
 */
fun hasStrengthToPick(document: Document): Boolean {
    val outline = shownOutline(document.imageSize, document.transform)
    return document.visibleMarks().any { (style, shape) -> style.hasStrength && shape.isLeftInside(outline) }
}

private val RedactionStyle?.hasStrength: Boolean get() = this is RedactionStyle.Blur || this is RedactionStyle.Pixelate

/** What the visible layers draw, bottom first, each part in one style with what was erased from it. An added image has none. */
private fun Document.visibleMarks(): List<Pair<RedactionStyle?, LayerShape>> =
    layers.filterNot { it.hidden }.flatMap { it.shape.styleRuns() }
