package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.geometry.Point

/** The words being typed on the image. [EditorUiState.Ready.document] shows them, and history records one step when typing ends. */
data class TypingState(
    val text: LayerShape.Text,
    /** Where the finger opened the words, in source image pixels, for the caret. */
    val tapped: Point,
)
