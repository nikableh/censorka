package moe.nikableh.censorka.ui.editor

/**
 * The exclusive tools of frame 2's toolbar, in its order. One finger uses the picked tool, and one is always picked. The
 * ruler is a toggle that works beside any tool ([RulerState.isOn]), and crop and straighten is a session of its own
 * ([CropState]), so neither is here.
 */
enum class EditorTool {
    /** Pans the view, while the options row offers the Original button. */
    Hand,
    Brush,
    Select,

    /** A tap on the image starts a text there, and one on a text opens its words. */
    Text,

    /** Moves and resizes the current layer, and a tap on a layer makes it current. The only tool that edits layers. */
    Pointer,
    ;

    /** Whether the tool makes strokes or shapes, which take a style. */
    val draws: Boolean get() = this == Brush || this == Select
}
