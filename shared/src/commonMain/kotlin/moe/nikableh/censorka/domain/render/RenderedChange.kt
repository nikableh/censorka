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

/** The paints a change sets, and where it does. */
internal data class ChangedArea(
    val paints: Set<Paint>,
    val cut: ChangeCut,
)

/**
 * What differs between the draw steps [before] and [after] inside [within] of a preview [size] pixels large, or null
 * when nothing does. The lower members of [split] count as changed.
 */
internal fun changedArea(
    before: List<List<Paint>>,
    after: List<List<Paint>>,
    size: ImageSize,
    imageSize: ImageSize,
    within: PixelRect,
    split: SplitGroups? = null,
): ChangedArea? {
    val scale = imageSize.scaleTo(size.width, size.height)
    val changed = changedPaints(before, after, scale) + split?.lower.orEmpty()
    val cut = changeCut(changed, after, size, imageSize, within) ?: return null
    val whole = split?.let { changeSource(it.steps, cut.area, scale, PixelRect.of(size)) } ?: cut.read
    return ChangedArea(changed, cut.copy(read = cut.read.union(whole)))
}

/** Where [changed] lies inside [within] of a preview [size] pixels large, or null when it does not. */
private fun changeCut(
    changed: Set<Paint>,
    steps: List<List<Paint>>,
    size: ImageSize,
    imageSize: ImageSize,
    within: PixelRect,
): ChangeCut? {
    val scale = imageSize.scaleTo(size.width, size.height)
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
 * has, and of each blur or pixelate step over one of those, since it samples what lies below it. In a preview at [scale]
 * either of two paints can reach a pixel past its shape, so they count as meeting when two pixels apart.
 */
internal fun changedPaints(
    before: List<List<Paint>>,
    after: List<List<Paint>>,
    scale: Float,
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
            if (under.none { changedBelow -> step.any { it.meets(changedBelow, slack = 2f / scale) } }) continue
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
                blurSource(over, step.maxOf { it.effect } * scale, image.width, image.height).intersect(box)
            } else {
                box
            }
        read = read.union(reached)
    }
    return read
}

internal val List<Paint>.isEffect: Boolean get() = first().isEffect

internal fun Paint.meets(
    other: Paint,
    slack: Float = 1f,
): Boolean {
    val a = shape.bounds()?.inflate(slack) ?: return false
    val b = other.shape.bounds() ?: return false
    return a.meets(b)
}

/** The pixels of a preview at [scale] the paint may cover, with one of slack for how the rasterizer rounds. */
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
