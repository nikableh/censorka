package moe.nikableh.censorka.ui.editor

/**
 * The exclusive tools of frame 2's toolbar. One finger uses the current tool, and with [None] it pans the view while
 * the options row offers the Original button. The ruler is a toggle that works beside any tool ([RulerState.isOn]), and crop and straighten is a
 * session of its own ([CropState]), so neither is here.
 */
enum class EditorTool {
    Brush,
    Select,

    /** Moves and resizes the current layer, and a tap on a layer makes it current. The only tool that edits layers. */
    Pointer,

    /** A second tap on the picked tool put it down. */
    None,
}
