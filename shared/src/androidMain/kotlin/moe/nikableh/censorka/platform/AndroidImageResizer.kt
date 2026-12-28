package moe.nikableh.censorka.platform

import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.FlattenResult
import moe.nikableh.censorka.data.export.FlattenedImage
import moe.nikableh.censorka.data.export.ImageResizer
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.render.resizedTo

/**
 * A gain map is placed by its share of the picture, not by its pixels, so the one of the full image also fits a resized or
 * stretched copy.
 */
class AndroidImageResizer(
    private val dispatchers: AppDispatchers,
) : ImageResizer {
    override suspend fun resize(
        image: FlattenedImage,
        size: ImageSize,
    ): FlattenResult =
        withContext(dispatchers.compute) {
            if (image !is BitmapImage) return@withContext FlattenResult.Failed(ExportFailure.WriteFailed)
            try {
                FlattenResult.Flattened(BitmapImage(image.bitmap.resizedTo(size), image.gainMap))
            } catch (e: OutOfMemoryError) {
                FlattenResult.Failed(ExportFailure.NotEnoughMemory)
            }
        }
}
