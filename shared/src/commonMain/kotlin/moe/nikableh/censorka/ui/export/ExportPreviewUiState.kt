package moe.nikableh.censorka.ui.export

import moe.nikableh.censorka.data.export.ExportFailure

/**
 * The full screen preview Export opens from its thumbnail. Both files encode while Export shows, open or not, so the
 * preview has them when it opens.
 */
data class ExportPreviewUiState(
    val open: Boolean = false,
    /** The file Save copy would write now, encoded at the current format and quality, so its loss shows. */
    val result: PreviewImage = PreviewImage.Encoding,
    /** The source with the crop and turns applied and no layers, encoded without loss, so both sides line up. */
    val original: PreviewImage = PreviewImage.Encoding,
)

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
