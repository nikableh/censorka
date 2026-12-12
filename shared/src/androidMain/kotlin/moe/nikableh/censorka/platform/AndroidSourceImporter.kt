package moe.nikableh.censorka.platform

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.image.ImportedSource
import moe.nikableh.censorka.data.image.SourceImporter
import moe.nikableh.censorka.domain.draft.SourceInfo
import okio.source
import java.io.FileNotFoundException

/** Reads content URIs from the document picker, the clipboard and share intents. */
class AndroidSourceImporter(
    private val context: Context,
    private val dispatchers: AppDispatchers,
) : SourceImporter {
    private val resolver: ContentResolver get() = context.contentResolver

    override suspend fun open(uri: String): ImportedSource? =
        withContext(dispatchers.io) {
            val parsed = Uri.parse(uri)
            // openInputStream also reads file URIs, which could point into this app's own storage
            if (parsed.scheme != ContentResolver.SCHEME_CONTENT) return@withContext null
            val stream =
                try {
                    resolver.openInputStream(parsed)
                } catch (e: FileNotFoundException) {
                    null
                } catch (e: SecurityException) {
                    null
                } ?: return@withContext null
            val media = mediaItemOf(parsed)
            val info =
                SourceInfo(
                    mimeType = mimeType(parsed),
                    displayName = queryString(parsed, OpenableColumns.DISPLAY_NAME),
                    uri = uri,
                    relativePath = media?.let { queryString(it, MediaStore.MediaColumns.RELATIVE_PATH) },
                    // The URI's own volume segment is often "external", which spans the SD card as well
                    volume = media?.let { queryString(it, MediaStore.MediaColumns.VOLUME_NAME) },
                )
            ImportedSource(info, stream.source())
        }

    private fun mimeType(uri: Uri): String? =
        try {
            resolver.getType(uri)
        } catch (e: SecurityException) {
            null
        }

    /** Same folder needs its folder and volume. Only MediaStore items have them, and a document URI maps to one when it can. */
    private fun mediaItemOf(uri: Uri): Uri? =
        when {
            uri.authority == MediaStore.AUTHORITY -> uri
            DocumentsContract.isDocumentUri(context, uri) -> mediaUriOf(uri)
            else -> null
        }

    private fun mediaUriOf(documentUri: Uri): Uri? =
        try {
            MediaStore.getMediaUri(context, documentUri)
        } catch (e: SecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: IllegalStateException) {
            null
        }

    private fun queryString(
        uri: Uri,
        column: String,
    ): String? =
        try {
            resolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(column)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        } catch (e: SecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: UnsupportedOperationException) {
            null
        }
}
