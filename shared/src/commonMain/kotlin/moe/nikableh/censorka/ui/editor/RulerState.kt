package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.settings.SnapSteps

/**
 * The ruler toggle and its angle, frames 5 to 7, 37, 38 and 45. None of this goes in the draft. The ruler's position
 * and a twist in progress are Compose state in the app, which reports the angle once on gesture end.
 *
 * [angleDegrees] reads counterclockwise from 0 until 180, measured on the image after flips, quarter turns and
 * straighten, with the view rotation ignored.
 */
data class RulerState(
    val isOn: Boolean = false,
    val angleDegrees: Float = 0f,
    /** Off in the snap step menu turns this off for the open image only. */
    val angleSnap: Boolean = true,
    /** From Settings. The snap step menu writes it back. */
    val snapStepDegrees: Int = SnapSteps.DEFAULT,
    /** Match angle mode, frame 38, waits for two points along a line of text. */
    val matchingAngle: Boolean = false,
    /** Unavailable after a match angle lift that set nothing, saying why. The mode stays open for another try. */
    val matchAngleLift: Availability = Availability.Available,
) {
    /**
     * The step a twist snaps to, or null while angle snap is off. The app snaps the live angle with
     * [moe.nikableh.censorka.domain.geometry.snapRulerAngle] and ticks when
     * [moe.nikableh.censorka.domain.geometry.crossedSnap] says a move crossed a step.
     */
    val activeSnapStep: Int? get() = snapStepDegrees.takeIf { angleSnap }
}
