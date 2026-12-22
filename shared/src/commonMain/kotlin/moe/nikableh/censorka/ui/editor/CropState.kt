package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.orientedSize

/**
 * One crop and straighten session, frame 12. Changes stay here until Apply records them as one history step, and
 * Cancel drops them. A crop drag in progress is Compose state, drawn through [CropEdit.dragged] and reported once
 * on gesture end.
 */
data class CropState(
    val edit: CropEdit,
    /** The corners of the open Corners step, frame 12d, which the edit takes on Done. Null outside the step. */
    val placing: PageCorners? = null,
) {
    /** The transform Apply records, with the aspect preset inside. */
    val transform: ImageTransform get() = edit.transform

    /** What the canvas shows: the edit, or in the Corners step the photo it takes its page from. */
    val shown: CropEdit get() = if (placing == null) edit else edit.wholePhoto()

    /** The image on the canvas after flips and turns, before straighten. The crop frame and [rect] are in its pixels. */
    val orientedSize: ImageSize get() = shown.orientedSize

    /** The size of the file, or in the Corners step that of the flat page. */
    val outputSize: ImageSize get() = placing?.let { orientedSize(it.flatSize(edit.photoSize), edit.quarterTurns) } ?: edit.outputSize

    /** The crop as shown, in oriented image pixels, inside the straightened image. */
    val rect: Rect get() = edit.crop

    /** Width over height that a crop drag keeps, or null for Free. */
    val aspectRatio: Float? get() = edit.aspectRatio
}
