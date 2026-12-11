package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.document.ImageTransform

/**
 * One crop and straighten session, frame 12. Changes stay here until Apply records them as one history step, and
 * Cancel drops them. A crop drag in progress is Compose state, reported once on gesture end.
 */
data class CropState(
    /** The transform as it would be applied, with the aspect preset inside. */
    val transform: ImageTransform,
)
