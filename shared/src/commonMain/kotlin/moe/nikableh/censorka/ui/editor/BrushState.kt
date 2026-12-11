package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.TipShape

/** The brush for new strokes, set in frame 4. [width] is in image pixels. */
data class BrushState(
    val width: Float = DEFAULT_WIDTH,
    val tip: TipShape = TipShape.Round,
    val caps: EndCaps = EndCaps.Round,
    /** Keeps the brush the same size on screen, so zooming in gives a finer stroke. */
    val fixedSizeOnScreen: Boolean = false,
) {
    companion object {
        const val DEFAULT_WIDTH: Float = 24f
    }
}
