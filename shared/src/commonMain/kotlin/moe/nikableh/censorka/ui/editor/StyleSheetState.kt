package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LogScale
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize

/** What the open style sheet changes. */
sealed interface StyleTarget {
    /** Frames 3, 4 and 32, the style new strokes and regions get and the brush. Changes are not history steps. */
    data object NewLayers : StyleTarget

    /** Frame 35, Change style on one layer. The sheet records as one undo step. */
    data class Layer(
        val id: LayerId,
        val layer: LayerRef,
    ) : StyleTarget
}

/** Frame 35's width row: a stroke's [width] in image pixels and the slider's [scale]. */
data class StrokeWidth(
    val width: Float,
    val scale: LogScale,
)

/**
 * Frame 4's brush size and end caps in the Redaction style sheet. [imageSize] turns the size into image pixels. It is
 * null in Settings, which has no image and shows the size as a percent.
 */
data class BrushControls(
    val brush: Brush,
    val imageSize: ImageSize? = null,
)

/**
 * The style sheet of frames 3, 4, 32 and 35 while it is open, also while the custom colour dialog or the eyedropper sits
 * over it. [style] shows every change at once.
 */
data class StyleSheetState(
    val target: StyleTarget,
    val style: RedactionStyle,
    /** Null for regions and for the new layer style, which have no width row. */
    val strokeWidth: StrokeWidth? = null,
    /** Set for the new layer style only, which also holds the brush. */
    val brush: BrushControls? = null,
    /** Every control in the sheet. Unavailable with the reason while the layer is locked. */
    val edit: Availability = Availability.Available,
)
