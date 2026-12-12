package moe.nikableh.censorka.export

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.SaveRequest
import moe.nikableh.censorka.data.export.SaveResult
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.platform.AndroidPhotoSaver
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Overwrite through a document provider that writes to a file and records how it was opened. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OverwriteTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val original by lazy { folder.newFile("IMG_0412.jpg").apply { writeBytes(ORIGINAL) } }
    private val provider by lazy {
        Robolectric.setupContentProvider(RecordingProvider::class.java, AUTHORITY).also { it.file = original }
    }
    private val saver =
        AndroidPhotoSaver(
            ApplicationProvider.getApplicationContext(),
            AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined),
        )

    @Test
    fun aMissingEncodedFileNeverTouchesTheOriginal() =
        runBlocking {
            provider
            val result = saver.save(request(File(folder.root, "gone/image-7f3a.jpg")))
            assertEquals(SaveResult.Failed(ExportFailure.WriteFailed), result)
            assertTrue("The original was opened: ${provider.modes}", provider.modes.isEmpty())
            assertArrayEquals(ORIGINAL, original.readBytes())
        }

    @Test
    fun anEmptyEncodedFileNeverTouchesTheOriginal() =
        runBlocking {
            provider
            val result = saver.save(request(folder.newFile("empty.jpg")))
            assertEquals(SaveResult.Failed(ExportFailure.WriteFailed), result)
            assertTrue(provider.modes.isEmpty())
            assertArrayEquals(ORIGINAL, original.readBytes())
        }

    @Test
    fun anEncodedFileReplacesTheOriginal() =
        runBlocking {
            provider
            val encoded = folder.newFile("image-7f3a.jpg").apply { writeBytes(byteArrayOf(9, 8)) }
            val result = saver.save(request(encoded))
            assertTrue("$result", result is SaveResult.Saved)
            assertEquals(listOf("wt"), provider.modes)
            assertArrayEquals(byteArrayOf(9, 8), original.readBytes())
        }

    private fun request(encoded: File) =
        SaveRequest(
            encodedPath = encoded.path,
            target = SaveTarget.Overwrite,
            format = ExportFormat.Jpeg,
            displayName = "image-7f3a.jpg",
            source = SourceInfo("image/jpeg", displayName = "IMG_0412.jpg", uri = "content://$AUTHORITY/IMG_0412.jpg"),
        )

    class RecordingProvider : ContentProvider() {
        lateinit var file: File
        val modes = mutableListOf<String>()

        override fun openFile(
            uri: Uri,
            mode: String,
        ): ParcelFileDescriptor {
            modes += mode
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }

        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = null

        override fun getType(uri: Uri): String = "image/jpeg"

        override fun insert(
            uri: Uri,
            values: ContentValues?,
        ): Uri? = null

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0
    }

    private companion object {
        const val AUTHORITY = "moe.nikableh.censorka.test.documents"
        val ORIGINAL = byteArrayOf(1, 2, 3, 4)
    }
}
