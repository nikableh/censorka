package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.TransformControl
import moe.nikableh.censorka.domain.geometry.TransformTab

/**
 * What the Select tool draws next, frame 8, and what Pointer edits: the current layer, frames 10 and 19, or a group.
 * Select draws areas that become region layers on lift.
 */
data class SelectionState(
    /** The shape the next drag draws. */
    val shape: SelectionShape = SelectionShape.Rectangle,
    /** The shapes switched to their second form, Square for Rectangle and Circle for Ellipse. Each keeps its own. */
    val squareForms: Set<SelectionShape> = emptySet(),
    /**
     * The current layer while Pointer is picked and crop is closed, or null after a tap on nothing deselected it and
     * while there is a [group].
     */
    val layer: LayerSelection? = null,
    /**
     * The checked rows of [LayersPanelState.checked] that are not locked, bottom first, while Pointer is picked and at
     * least two are. They move, hide, show and go together, which nothing refuses.
     */
    val group: List<LayerId> = emptyList(),
    /** Every layer of the [group] is hidden, so its eye is closed and shows them. */
    val groupHidden: Boolean = false,
) {
    /** The next drag draws a square or a circle. */
    val drawsSquare: Boolean get() = shape in squareForms
}

/** The current layer as Pointer edits it. */
data class LayerSelection(
    val id: LayerId,
    /** Move, resize, turn and nudge. */
    val edit: Availability,
    val delete: Availability,
    /** What fingers on the image leave as it is, menu open or not. The menu's dials and keys still change it. */
    val locks: Set<TransformControl> = emptySet(),
    /** A resize keeps the layer's proportions, by its handles, the dial and the keys alike. */
    val linked: Boolean = true,
    /** Frame 19's transform menu, or null while it is closed. */
    val transform: TransformMenu? = null,
    /**
     * A second tap switched an unlocked polygon to its corners, which move, add and remove one by one in place of the
     * box handles. Another tap switches back.
     */
    val corners: Boolean = false,
    /** The corner a tap or a drag marked last, which Remove corner takes. Only while [corners] is on. */
    val markedCorner: Int? = null,
    /** Remove corner, which shows only while [corners] is on. */
    val removeCorner: Availability = Availability.Unavailable(UnavailableReason.NoCornerMarked),
    /** Change style, which only a shape has. Null for a stroke layer, whose strokes keep the style they were drawn in, and for an image. */
    val restyle: Availability? = null,
    /** The layer as it is now, for the name and style frame 10 draws. */
    val layer: Layer? = null,
) {
    companion object {
        /** An arrow key nudges by 1 image pixel, and by this many with Shift. */
        const val LONG_NUDGE: Float = 10f
    }
}

/** Frame 19's transform menu for the current layer. */
data class TransformMenu(
    /** The tab whose dial and keys show. */
    val tab: TransformTab = TransformTab.X,
    /** Every tab in the order they stand, Size or Width and Height as [LayerSelection.linked] says. */
    val tabs: List<TransformTab> = tabsFor(linked = true),
    /**
     * Degrees clockwise on screen: a rectangle's or ellipse's own angle, or for a layer that stores none the turn since
     * the menu opened.
     */
    val degrees: Float = 0f,
    /** The key that lowers the [tab]'s value and the one that raises it. */
    val less: Availability = Availability.Available,
    val more: Availability = Availability.Available,
    /** Puts back the place, size and angle the layer had when the menu opened. */
    val reset: Availability = Availability.Unavailable(UnavailableReason.NothingToReset),
) {
    companion object {
        /** A held key makes this many of its steps at once. */
        const val HELD_STEPS: Int = 10

        fun tabsFor(linked: Boolean): List<TransformTab> =
            TransformTab.entries - if (linked) setOf(TransformTab.Width, TransformTab.Height) else setOf(TransformTab.Size)
    }
}
