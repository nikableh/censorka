package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize

/**
 * Frame 4's brush size and end caps in the Redaction style sheet. While [erasing] the size is the eraser's. [imageSize] turns the size into image pixels. It is
 * null in Settings, which has no image and shows the size as a percent.
 */
data class BrushControls(
    val brush: Brush,
    val imageSize: ImageSize? = null,
    val erasing: Boolean = false,
)

/**
 * The Redaction style sheet of frames 3, 4 and 32 while it is open, also while the custom colour dialog or the
 * eyedropper sits over it: the style the next stroke or shape gets, and the brush. [style] shows every change at once.
 * Changes are not history steps.
 */
data class StyleSheetState(
    val style: RedactionStyle,
    val brush: BrushControls,
)
