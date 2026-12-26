package moe.nikableh.censorka.data.image

import moe.nikableh.censorka.domain.geometry.ImageSize

/**
 * Decodes image files. Source pixels in Censorka are the decoded pixels with the EXIF orientation applied, the way
 * every viewer shows the image, so the layers and the preview share one frame.
 */
interface PhotoDecoder {
    /** The size of the image at [path], orientation applied. Null when the file does not decode. */
    suspend fun readSize(path: String): ImageSize?
}
