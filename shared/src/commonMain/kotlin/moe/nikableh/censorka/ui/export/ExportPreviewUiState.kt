package moe.nikableh.censorka.ui.export

import moe.nikableh.censorka.data.export.ExportFailure

/** The full screen preview Export opens from its thumbnail. */
sealed interface ExportPreviewUiState {
    data object Closed : ExportPreviewUiState

    data class Open(
        /** Picked with a tap and kept until the other side is tapped. Every opening starts on [PreviewSide.Result]. */
        val side: PreviewSide,
        /** The file Save copy would write now, encoded at the current format and quality, so its loss shows. */
        val result: PreviewImage,
        /** The source with the crop and turns applied and no layers, encoded without loss, so both sides line up. */
        val original: PreviewImage,
    ) : ExportPreviewUiState
}

enum class PreviewSide {
    Result,
    Original,
}

sealed interface PreviewImage {
    data object Encoding : PreviewImage

    /** An encoded file in the export cache, and its size in pixels. */
    data class Ready(
        val path: String,
        val width: Int,
        val height: Int,
    ) : PreviewImage

    data class Failed(
        val reason: ExportFailure,
    ) : PreviewImage
}
