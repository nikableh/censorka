package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.RedactionStyle

/**
 * The Redaction style sheet of frames 3, 4 and 32 while it is open, also while the custom colour dialog or the
 * eyedropper sits over it: the style the next stroke or shape gets, and the brush. [style] shows every change at once.
 * Changes are not history steps.
 */
data class StyleSheetState(
    val style: RedactionStyle,
    val brush: Brush,
)

/** What a finger on the image picks for the style sheet. */
sealed interface StylePick {
    /** The eyedropper of frame 34 aims at a colour. */
    data object Colour : StylePick
}
