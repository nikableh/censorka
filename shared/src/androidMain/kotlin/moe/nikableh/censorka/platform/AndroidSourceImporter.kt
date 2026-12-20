package moe.nikableh.censorka.platform

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.image.ImportedSource
import moe.nikableh.censorka.data.image.SourceImporter
import moe.nikableh.censorka.domain.draft.SourceInfo
import okio.source
import java.io.FileNotFoundException

/** Reads content URIs from the photo picker, the clipboard and share intents. */
class AndroidSourceImporter(
    private val context: Context,
    private val dispatchers: AppDispatchers,
) : SourceImporter {
    private val resolver: ContentResolver get() = context.contentResolver

    override suspend fun open(uri: String): ImportedSource? =
        withContext(dispatchers.io) {
            val parsed = uri.toUri()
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
            ImportedSource(SourceInfo(mimeType(parsed)), stream.source())
        }

    private fun mimeType(uri: Uri): String? =
        try {
            resolver.getType(uri)
        } catch (e: SecurityException) {
            null
        }
}
