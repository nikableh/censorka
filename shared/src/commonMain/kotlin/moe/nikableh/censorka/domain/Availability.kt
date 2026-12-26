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
    LayerAtMinimumSize,

    /** A lasso or polygon has a neck or crossing too narrow to move the asked amount without uncovering pixels. */
    OutlineTooTight,
    LayerHasNoArea,

    /** A coordinate or size would stop being a finite float. */
    LayerOutOfRange,

    /** A brush stroke into a region. */
    LayerIsNotAStroke,

    /** A brush stroke into an added image. */
    LayerIsAnImage,

    /** A brush stroke into a text. */
    LayerIsAText,

    /** An erase on a region, an added image or a text. */
    OnlyStrokesErase,

    /** Delete in the layers panel while the image has no layers. */
    NoLayersToDelete,

    /** Move, resize, turn, a brush stroke, delete or merge down on a locked layer. */
    LayerLocked,

    /** A drag on a layer while the transform menu's locks hold both X and Y, or two fingers while they hold everything. */
    TransformLocked,

    /** Reset in the transform menu while the layer is as it was when the menu opened. */
    NothingToReset,

    /** Keep metadata on Export for a photo that has none. */
    NoMetadata,

    /** Keep HDR on Export while the format is one that cannot hold it. */
    OnlyJpegKeepsHdr,

    /** A brush stroke into a hidden layer, or merge down of one. */
    LayerHidden,

    /** The ruler angle field does not hold a whole number from 0 to 359. */
    RulerAngleInvalid,

    /** The brush size field or one of crop's two does not hold a whole number of pixels in the range it names. */
    PixelsOutOfRange,

    /** Match angle lifted too close to where it started to give a direction. */
    MatchAnglePointsTooClose,

    /** The hex field of the custom colour dialog does not hold six hex digits. */
    ColourHexInvalid,

    /** Open image or Paste while another image is still being copied into a new draft. */
    ImageOpening,

    /** Paste image while the clipboard holds no image. */
    ClipboardHasNoImage,

    /** Take photo found no camera app to open after all, or no room for the photo. The button hides when there is none. */
    CameraNotOpened,

    /** The rename field holds more than [moe.nikableh.censorka.domain.document.Layer.MAX_NAME_LENGTH] characters. */
    LayerNameTooLong,

    /** Undo, redo and history jumps while crop and straighten is open. Apply or Cancel first. */
    CropOpen,

    /** Save copy, Share or Copy while another export of this image is still running. */
    ExportRunning,

    /** Remove corner before a tap on a polygon's corner has marked one. */
    NoCornerMarked,

    /** Remove corner on a polygon with [moe.nikableh.censorka.domain.geometry.MIN_POLYGON_CORNERS] corners. */
    PolygonAtMinimumCorners,

    /** An empty new layer or Merge down while the current layer is a new empty one. */
    LayerStillEmpty,

    /** Merge down on the bottom layer. */
    NoLayerBelow,

    /** Merge down into a hidden layer. */
    LayerBelowHidden,

    /** Merge down into a locked layer. */
    LayerBelowLocked,

    /** Merge down of an added image, or into one. */
    ImagesDoNotMerge,

    /** Merge down of a text, or into one. */
    TextDoesNotMerge,

    /** Undo and redo while words are typed on the image. */
    TypingOpen,

    /** A tap that picks a strength landed on no blur or pixelate. */
    NoStrengthThere,

    /** Picking a strength while no blur or pixelate shows on the image. */
    NoStrengthOnImage,
}
