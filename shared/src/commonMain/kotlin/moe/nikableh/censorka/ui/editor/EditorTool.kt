package moe.nikableh.censorka.ui.editor

/**
 * The exclusive tools of frame 2's toolbar. One finger uses the current tool, and with [None] it pans the view and
 * holds to compare. The ruler is a toggle that works beside either tool ([RulerState.isOn]), and crop and straighten
 * is a session of its own ([CropState]), so neither is here.
 */
enum class EditorTool {
    Brush,
    Select,

    /** A second tap on the picked tool put it down. */
    None,
}
