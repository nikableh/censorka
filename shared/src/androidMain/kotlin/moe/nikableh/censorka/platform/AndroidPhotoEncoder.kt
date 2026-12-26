package moe.nikableh.censorka.platform

import android.graphics.Bitmap
import android.os.Build
import android.system.ErrnoException
import android.system.OsConstants
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.export.EncodeResult
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.FlattenedImage
import moe.nikableh.censorka.data.export.PhotoEncoder
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.render.clearGainmap
import java.io.FileOutputStream
import java.io.IOException

/**
 * Encodes with `Bitmap.compress`, which writes a fresh file from pixels alone. It never sees the source's EXIF, XMP,
 * IPTC or ICC blocks, so none can be copied. WebP is lossy WebP. A gain map in a JPEG makes it Ultra HDR.
 */
class AndroidPhotoEncoder(
    private val dispatchers: AppDispatchers,
) : PhotoEncoder {
    override suspend fun encode(
        image: FlattenedImage,
        format: ExportFormat,
        quality: Int,
        outputPath: String,
    ): EncodeResult =
        withContext(dispatchers.io) {
            if (image !is BitmapImage) return@withContext EncodeResult.Failed(ExportFailure.WriteFailed)
            val bitmap = image.bitmap
            bitmap.clearGainmap()
            if (image.gainMap != null && format.holdsHdr && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                bitmap.gainmap = image.gainMap
            }
            try {
                val written = FileOutputStream(outputPath).use { bitmap.compress(format.compressFormat(), quality.coerceIn(0, 100), it) }
                if (written) EncodeResult.Encoded else EncodeResult.Failed(ExportFailure.WriteFailed)
            } catch (e: IOException) {
                EncodeResult.Failed(e.failure())
            } catch (e: OutOfMemoryError) {
                EncodeResult.Failed(ExportFailure.NotEnoughMemory)
            }
        }

    private fun ExportFormat.compressFormat(): Bitmap.CompressFormat =
        when (this) {
            ExportFormat.Png -> Bitmap.CompressFormat.PNG
            ExportFormat.Jpeg -> Bitmap.CompressFormat.JPEG
            ExportFormat.Webp -> Bitmap.CompressFormat.WEBP_LOSSY
        }
}

/** A full disk is the one write failure the user can fix, so it gets its own reason. */
internal fun IOException.failure(): ExportFailure {
    var cause: Throwable? = this
    while (cause != null) {
        if (cause is ErrnoException && cause.errno == OsConstants.ENOSPC) return ExportFailure.StorageFull
        if (cause.message?.contains("ENOSPC") == true) return ExportFailure.StorageFull
        cause = cause.cause
    }
    return ExportFailure.WriteFailed
}
