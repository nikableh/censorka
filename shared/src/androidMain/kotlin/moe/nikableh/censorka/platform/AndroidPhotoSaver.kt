package moe.nikableh.censorka.platform

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.export.ALBUM_FOLDER
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.PhotoSaver
import moe.nikableh.censorka.data.export.SaveRequest
import moe.nikableh.censorka.data.export.SaveResult
import java.io.File
import java.io.IOException

/**
 * Saves to the album through MediaStore, which needs no storage permission for files the app creates. Each save
 * inserts a new item, pending until it is written.
 */
class AndroidPhotoSaver(
    private val context: Context,
    private val dispatchers: AppDispatchers,
) : PhotoSaver {
    private val resolver: ContentResolver get() = context.contentResolver

    override suspend fun save(request: SaveRequest): SaveResult =
        withContext(dispatchers.io) {
            val uri = insertPending(request) ?: return@withContext SaveResult.Failed(ExportFailure.WriteFailed)
            try {
                File(request.encodedPath).inputStream().use { input ->
                    val out = resolver.openOutputStream(uri, "w") ?: throw IOException("No stream for the new item")
                    out.use { input.copyTo(it) }
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                SaveResult.Saved(uri.toString())
            } catch (e: IOException) {
                failed(uri, e.failure())
            } catch (e: SecurityException) {
                failed(uri, ExportFailure.NoWriteAccess)
            } catch (e: IllegalStateException) {
                failed(uri, ExportFailure.WriteFailed)
            } catch (e: UnsupportedOperationException) {
                failed(uri, ExportFailure.WriteFailed)
            }
        }

    /** Null when MediaStore would not take the item, so nothing was written. */
    private fun insertPending(request: SaveRequest): Uri? {
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, request.displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, request.format.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$ALBUM_FOLDER/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        return try {
            resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: SecurityException) {
            null
        } catch (e: IllegalStateException) {
            // "Failed to build unique file" when every numbered name is taken
            null
        }
    }

    private fun failed(
        uri: Uri,
        reason: ExportFailure,
    ): SaveResult {
        try {
            resolver.delete(uri, null, null)
        } catch (e: SecurityException) {
            // A pending row nobody owns is removed by MediaStore after a week
        } catch (e: IllegalArgumentException) {
            // Same
        }
        return SaveResult.Failed(reason)
    }
}
