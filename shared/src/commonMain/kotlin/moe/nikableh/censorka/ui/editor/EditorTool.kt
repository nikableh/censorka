package moe.nikableh.censorka.ui.editor

/**
 * The exclusive tools of frame 2's toolbar. One finger uses the current tool. The ruler is a toggle that works beside
 * either tool ([RulerState.isOn]), and crop and straighten is a session of its own ([CropState]), so neither is here.
 */
enum class EditorTool {
    Brush,
    Select,
}
