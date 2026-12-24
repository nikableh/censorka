package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.RedactionStyle

/**
 * The style sheet of frames 3, 4 and 32 while it is open, also while the custom colour dialog or the eyedropper sits
 * over it: the style the next stroke or shape gets, and the brush. [target] says which of them it shows. [style] shows
 * every change at once. Changes are not history steps. For [EditorSheet.LayerStyle] [style] is the selected shape's, and
 * all the sheet changed is one step.
 */
data class StyleSheetState(
    val style: RedactionStyle,
    val brush: Brush,
    val target: StyleTarget,
    /** Whether the image has a blur or pixelate whose strength a tap can take. */
    val strengthPick: Availability = Availability.Available,
)

/** What a finger on the image picks for the style sheet. */
sealed interface StylePick {
    /** The eyedropper of frame 34 aims at a colour. */
    data object Colour : StylePick

    /** A tap takes the strength of a blur or pixelate. [lastTap] says why the last one took none. */
    data class Strength(
        val lastTap: Availability = Availability.Available,
    ) : StylePick
}

/** What a style sheet sets. The brush and shapes share one style. */
enum class StyleTarget {
    /** The style and the end caps. */
    Brush,

    /** The end caps alone, since an erase has no style. */
    Eraser,

    /** The style alone. */
    Shapes,
}
