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

    /** Fill with no live selection drawn. */
    NoSelection,

    /** Delete in the layers panel with no row checked. */
    NoLayersChecked,

    /** Move, resize, restyle or delete on a locked layer. */
    LayerLocked,

    /** The ruler angle field does not hold a whole number from 0 to 179. */
    RulerAngleInvalid,

    /** Match angle lifted too close to where it started to give a direction. */
    MatchAnglePointsTooClose,

    /** The hex field of the custom colour dialog does not hold six hex digits. */
    ColourHexInvalid,

    /** Open image or Paste while another image is still being copied into a new draft. */
    ImageOpening,

    /** The rename field holds more than [moe.nikableh.censorka.domain.document.Layer.MAX_NAME_LENGTH] characters. */
    LayerNameTooLong,

    /** The template name field holds more than [moe.nikableh.censorka.domain.template.Template.MAX_NAME_LENGTH] characters. */
    TemplateNameTooLong,

    /** Undo, redo and history jumps while crop and straighten is open. Apply or Cancel first. */
    CropOpen,

    /** Overwrite on a source format Censorka cannot encode, such as HEIC or AVIF, frame 24. */
    OverwriteFormatNotWritable,

    /** Overwrite with no source URI to write through, such as a pasted image. */
    OverwriteNoSource,

    /** Overwrite when the platform no longer grants write access to the source, for example after a restore. */
    OverwriteNoAccess,

    /** Save copy, Share or Copy while another export of this image is still running. */
    ExportRunning,
}
