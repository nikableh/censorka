package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Rect

/**
 * One crop and straighten session, frame 12. Changes stay here until Apply records them as one history step, and
 * Cancel drops them. A crop drag in progress is Compose state, drawn through [CropEdit.constrained] and reported once
 * on gesture end.
 */
data class CropState(
    val edit: CropEdit,
) {
    /** The transform Apply records, with the aspect preset inside. */
    val transform: ImageTransform get() = edit.transform

    /** The image after flips and turns, before straighten. The crop frame and [rect] are in its pixels. */
    val orientedSize: ImageSize get() = edit.orientedSize

    /** The crop as shown, in oriented image pixels, inside the straightened image. */
    val rect: Rect get() = edit.crop

    /** Width over height that a crop drag keeps, or null for Free. */
    val aspectRatio: Float? get() = edit.aspectRatio
}
