package moe.nikableh.censorka.export

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.SaveRequest
import moe.nikableh.censorka.data.export.SaveResult
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.platform.AndroidPhotoSaver
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A save through a stand-in for MediaStore that keeps one item in a file. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlbumSaveTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var media: MediaProvider
    private val saver =
        AndroidPhotoSaver(
            ApplicationProvider.getApplicationContext(),
            AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined),
        )

    @Before
    fun setUp() {
        media = Robolectric.setupContentProvider(MediaProvider::class.java, MediaStore.AUTHORITY)
        media.file = folder.newFile("album item")
    }

    @Test
    fun aSaveAddsANewAlbumItemAndThenShowsIt() =
        runBlocking {
            val encoded = folder.newFile("image-7f3a.jpg").apply { writeBytes(byteArrayOf(9, 8)) }
            assertEquals(SaveResult.Saved(ITEM), saver.save(request(encoded)))
            assertArrayEquals(byteArrayOf(9, 8), media.file.readBytes())
            val inserted = media.inserted.single()
            assertEquals("Pictures/Censorka/", inserted.getAsString(MediaStore.MediaColumns.RELATIVE_PATH))
            assertEquals("image-7f3a.jpg", inserted.getAsString(MediaStore.MediaColumns.DISPLAY_NAME))
            assertEquals(1, inserted.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
            assertEquals(listOf(0), media.updated.map { it.getAsInteger(MediaStore.MediaColumns.IS_PENDING) })
            assertEquals(emptyList<Uri>(), media.deleted)
        }

    @Test
    fun aFailedSaveTakesItsItemBack() =
        runBlocking {
            val result = saver.save(request(File(folder.root, "gone/image-7f3a.jpg")))
            assertEquals(SaveResult.Failed(ExportFailure.WriteFailed), result)
            assertEquals(listOf(Uri.parse(ITEM)), media.deleted)
            assertEquals(emptyList<ContentValues>(), media.updated)
        }

    private fun request(encoded: File) = SaveRequest(encodedPath = encoded.path, format = ExportFormat.Jpeg, displayName = "image-7f3a.jpg")

    class MediaProvider : ContentProvider() {
        lateinit var file: File
        val inserted = mutableListOf<ContentValues>()
        val updated = mutableListOf<ContentValues>()
        val deleted = mutableListOf<Uri>()

        override fun onCreate() = true

        override fun insert(
            uri: Uri,
            values: ContentValues?,
        ): Uri {
            inserted += ContentValues(values)
            return Uri.parse(ITEM)
        }

        override fun openFile(
            uri: Uri,
            mode: String,
        ): ParcelFileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            updated += ContentValues(values)
            return 1
        }

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            deleted += uri
            return 1
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = null

        override fun getType(uri: Uri): String = "image/jpeg"
    }

    private companion object {
        const val ITEM = "content://media/external_primary/images/media/1"
    }
}
