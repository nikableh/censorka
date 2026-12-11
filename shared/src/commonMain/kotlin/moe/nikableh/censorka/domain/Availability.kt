package moe.nikableh.censorka.domain

/** Whether an action can run, and if not, why. The UI shows the reason next to the control. */
sealed interface Availability {
    data object Available : Availability

    data class Unavailable(
        val reason: UnavailableReason,
    ) : Availability

    val isAvailable: Boolean get() = this is Available
}

/** Typed reasons the app turns into text. */
enum class UnavailableReason {
    NothingToUndo,
    NothingToRedo,
    TemplateSizeMismatch,
    TemplateNameEmpty,
    TemplateHasNoLayers,
    LayerAtMinimumSize,

    /** A lasso or polygon has a neck or crossing too narrow to move the asked amount without uncovering pixels. */
    OutlineTooTight,
    LayerHasNoArea,

    /** A coordinate or size would stop being a finite float. */
    LayerOutOfRange,
    LayerIsNotAStroke,
    StrokeHasNoDirection,
}
