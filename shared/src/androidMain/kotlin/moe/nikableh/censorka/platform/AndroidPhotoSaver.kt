package moe.nikableh.censorka.platform

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.export.ALBUM_FOLDER
import moe.nikableh.censorka.data.export.ConsentRequest
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.FallbackReason
import moe.nikableh.censorka.data.export.PhotoSaver
import moe.nikableh.censorka.data.export.SaveRequest
import moe.nikableh.censorka.data.export.SaveResult
import moe.nikableh.censorka.data.export.SavedLocation
import moe.nikableh.censorka.data.export.SourceAccess
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.settings.SaveTarget
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Saves through MediaStore, which needs no storage permission for files the app creates. Album and Same folder insert
 * a new item, pending until it is written. Overwrite writes through the source URI in place, and asks Android's
 * consent dialog when the source is a media item Censorka did not create.
 */
class AndroidPhotoSaver(
    private val context: Context,
    private val dispatchers: AppDispatchers,
) : PhotoSaver {
    private val resolver: ContentResolver get() = context.contentResolver

    override suspend fun access(source: SourceInfo): SourceAccess =
        withContext(dispatchers.io) {
            val uri = source.uri?.let(Uri::parse)
            SourceAccess(
                folder = source.folder(),
                canOverwrite = uri != null && (canWrite(uri) || mediaUriOf(uri) != null),
            )
        }

    override suspend fun save(request: SaveRequest): SaveResult =
        withContext(dispatchers.io) {
            val file = File(request.encodedPath)
            when (request.target) {
                SaveTarget.Album -> {
                    when (val inserted = insert(file, request, ALBUM_FOLDER)) {
                        is Inserted.Saved -> SaveResult.Saved(SavedLocation(ALBUM_FOLDER, inserted.uri.toString()))
                        is Inserted.Refused -> SaveResult.Failed(ExportFailure.WriteFailed)
                        is Inserted.Failed -> SaveResult.Failed(inserted.reason)
                    }
                }

                SaveTarget.SameFolder -> {
                    saveNextToSource(file, request)
                }

                SaveTarget.Overwrite -> {
                    overwrite(file, request)
                }
            }
        }

    private fun saveNextToSource(
        file: File,
        request: SaveRequest,
    ): SaveResult {
        val folder = request.source.folder()
        if (folder != null) {
            when (val inserted = insert(file, request, folder)) {
                is Inserted.Saved -> return SaveResult.Saved(SavedLocation(folder, inserted.uri.toString()))

                is Inserted.Failed -> return SaveResult.Failed(inserted.reason)

                // MediaStore keeps images under DCIM and Pictures, so a source in Download or on a cloud drive lands here
                is Inserted.Refused -> Unit
            }
        }
        return when (val inserted = insert(file, request, ALBUM_FOLDER)) {
            is Inserted.Saved -> {
                SaveResult.SavedElsewhere(SavedLocation(ALBUM_FOLDER, inserted.uri.toString()), FallbackReason.FolderUnreachable)
            }

            is Inserted.Refused -> {
                SaveResult.Failed(ExportFailure.WriteFailed)
            }

            is Inserted.Failed -> {
                SaveResult.Failed(inserted.reason)
            }
        }
    }

    private fun insert(
        file: File,
        request: SaveRequest,
        folder: String,
    ): Inserted {
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, request.displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, request.format.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri =
            try {
                resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            } catch (e: IllegalArgumentException) {
                null
            } catch (e: SecurityException) {
                null
            } ?: return Inserted.Refused
        try {
            copy(file, uri, "w")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return Inserted.Saved(uri)
        } catch (e: IOException) {
            deleteQuietly(uri)
            return Inserted.Failed(e.failure())
        } catch (e: SecurityException) {
            deleteQuietly(uri)
            return Inserted.Failed(ExportFailure.NoWriteAccess)
        }
    }

    /**
     * Writes over the source. A document URI with a write grant takes the write as it is. Otherwise the media item
     * behind it does, once Android's consent dialog allowed it. The ViewModel passes the same request again after a
     * yes, so this tries the same steps in the same order.
     */
    private fun overwrite(
        file: File,
        request: SaveRequest,
    ): SaveResult {
        val source = request.source.uri?.let(Uri::parse) ?: return SaveResult.Failed(ExportFailure.NoWriteAccess)
        val tried = mutableListOf(source)
        mediaUriOf(source)?.takeIf { it != source }?.let(tried::add)
        for (uri in tried) {
            try {
                copy(file, uri, "wt")
                return SaveResult.Saved(SavedLocation(folder = null, uri = uri.toString()))
            } catch (e: SecurityException) {
                // RecoverableSecurityException included: the next URI, or the consent dialog, may still allow it
            } catch (e: FileNotFoundException) {
                return SaveResult.Failed(ExportFailure.SourceGone)
            } catch (e: IOException) {
                return SaveResult.Failed(e.failure())
            }
        }
        val media = tried.firstOrNull { it.isMediaItem() } ?: return SaveResult.Failed(ExportFailure.NoWriteAccess)
        return SaveResult.NeedsConsent(ConsentRequest(media.toString()))
    }

    private fun copy(
        file: File,
        uri: Uri,
        mode: String,
    ) {
        val out = resolver.openOutputStream(uri, mode) ?: throw IOException("No stream for the target")
        out.use { stream -> file.inputStream().use { it.copyTo(stream) } }
    }

    private fun deleteQuietly(uri: Uri) {
        try {
            resolver.delete(uri, null, null)
        } catch (e: SecurityException) {
            // A pending row nobody owns is removed by MediaStore after a week
        } catch (e: IllegalArgumentException) {
            // Same
        }
    }

    private fun canWrite(uri: Uri): Boolean {
        val flag = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        if (context.checkUriPermission(uri, Process.myPid(), Process.myUid(), flag) == PackageManager.PERMISSION_GRANTED) return true
        return resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
    }

    /** The MediaStore item for [uri], which `MediaStore.createWriteRequest` accepts. Null for any other provider. */
    private fun mediaUriOf(uri: Uri): Uri? =
        when {
            uri.isMediaItem() -> {
                uri
            }

            uri.authority == MediaStore.AUTHORITY -> {
                null
            }

            else -> {
                try {
                    if (DocumentsContract.isDocumentUri(context, uri)) MediaStore.getMediaUri(context, uri) else null
                } catch (e: SecurityException) {
                    null
                } catch (e: IllegalArgumentException) {
                    null
                } catch (e: IllegalStateException) {
                    null
                }
            }
        }

    // Photo picker URIs live under media too, but are read only and the consent dialog refuses them
    private fun Uri.isMediaItem(): Boolean = authority == MediaStore.AUTHORITY && pathSegments.none { it.startsWith("picker") }

    private sealed interface Inserted {
        class Saved(
            val uri: Uri,
        ) : Inserted

        /** MediaStore would not take the item there, so nothing was written. */
        data object Refused : Inserted

        class Failed(
            val reason: ExportFailure,
        ) : Inserted
    }
}

/** The source's folder as MediaStore names it, "DCIM/Camera", without the trailing slash it stores. */
private fun SourceInfo.folder(): String? = relativePath?.trim('/')?.takeIf { it.isNotEmpty() }
