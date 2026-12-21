package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.bounds

/** The decoded source at the size a live render works at, and at halves of it. */
interface ScaledSource {
    /** The whole image's size in pixels after [halvings]. */
    fun size(halvings: Int): ImageSize

    /** The pixels of [rect], inside [size] for the same [halvings]. */
    fun read(
        rect: PixelRect,
        halvings: Int,
    ): Pixels
}

/**
 * What [RedactionRenderer.renderChange] made: [pixels] over [area] of a preview [frame] pixels large, transparent where
 * nothing changed.
 */
class RenderedChange(
    val area: PixelRect,
    val frame: ImageSize,
    val pixels: Pixels,
)

/** The pixels a change sets, [area], and those it reads for them. */
internal data class ChangeCut(
    val area: PixelRect,
    val read: PixelRect,
)

/** Where [changed] lies inside [within] of a preview [size] pixels large, or null when it does not. */
internal fun changeCut(
    changed: Set<Paint>,
    steps: List<List<Paint>>,
    size: ImageSize,
    imageSize: ImageSize,
    within: PixelRect,
): ChangeCut? {
    val scale = size.width.toFloat() / imageSize.width
    val image = PixelRect.of(size)
    val area = changed.fold(PixelRect(0, 0, 0, 0)) { box, paint -> box.union(paint.boxAt(scale, image)) }.intersect(within)
    return if (area.isEmpty) null else ChangeCut(area, changeSource(steps, area, scale, image))
}

/** This rectangle of an image in the pixels of one [times] smaller, rounded outwards. */
internal fun PixelRect.shrunk(times: Int): PixelRect {
    val l = left.floorDiv(times)
    val t = top.floorDiv(times)
    return PixelRect(l, t, -((-right).floorDiv(times)) - l, -((-bottom).floorDiv(times)) - t)
}

/**
 * The paints whose pixels may differ between the draw steps [before] and [after]: those of every step only one of them
 * has, and of each blur or pixelate step over one of those, since it samples what lies below it.
 */
internal fun changedPaints(
    before: List<List<Paint>>,
    after: List<List<Paint>>,
): Set<Paint> {
    val kept = before.toSet().intersect(after.toSet())
    val changed = LinkedHashSet<Paint>()
    val gone = before.withIndex().filter { it.value !in kept }
    gone.forEach { changed += it.value }
    val below = mutableListOf<Paint>()
    for (step in after) {
        if (step in kept) {
            if (!step.isEffect) continue
            val at = before.indexOf(step)
            val under = below + gone.filter { it.index < at }.flatMap { it.value }
            if (under.none { changedBelow -> step.any { it.meets(changedBelow) } }) continue
        }
        changed += step
        below += step
    }
    return changed
}

/**
 * The pixels a render of [area] reads: [area] with what each blur over it reaches inside its group's box, and the whole
 * box of each pixelate group, whose blocks at the edge depend on all it covers.
 */
internal fun changeSource(
    steps: List<List<Paint>>,
    area: PixelRect,
    scale: Float,
    image: PixelRect,
): PixelRect {
    var read = area
    for (step in steps.asReversed()) {
        if (!step.isEffect) continue
        val box = step.fold(PixelRect(0, 0, 0, 0)) { all, paint -> all.union(paint.boxAt(scale, image)) }
        val over = box.intersect(read)
        if (over.isEmpty) continue
        val reached =
            if (step.first().style is RedactionStyle.Blur) {
                blurSource(over, step.blurSigma() * scale, image.width, image.height).intersect(box)
            } else {
                box
            }
        read = read.union(reached)
    }
    return read
}

private val List<Paint>.isEffect: Boolean get() = first().style.let { it is RedactionStyle.Blur || it is RedactionStyle.Pixelate }

private fun Paint.meets(other: Paint): Boolean {
    val a = shape.bounds()?.inflate(1f) ?: return false
    val b = other.shape.bounds() ?: return false
    return a.left <= b.right && b.left <= a.right && a.top <= b.bottom && b.top <= a.bottom
}

/** The pixels of a preview at [scale] the paint may cover, antialiased edges included. */
internal fun Paint.boxAt(
    scale: Float,
    image: PixelRect,
): PixelRect =
    shape
        .bounds()
        ?.let { Rect(it.left * scale, it.top * scale, it.right * scale, it.bottom * scale) }
        ?.inflate(1f)
        ?.covering()
        ?.intersect(image) ?: PixelRect(0, 0, 0, 0)
