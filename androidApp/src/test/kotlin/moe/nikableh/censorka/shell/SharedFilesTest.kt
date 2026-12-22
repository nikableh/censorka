package moe.nikableh.censorka.shell

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Other apps reach the folders `CensorkaApplication` gives the export cache and the camera's photos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SharedFilesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    // Robolectric creates a provider on first use. Until then FileProvider keeps the folders of the test before
    @Before
    fun startTheProvider() {
        context.contentResolver.acquireContentProviderClient("${context.packageName}.files")!!.close()
    }

    @Test
    fun theExportCacheIsServedByTheProvider() = assertServed(context.cacheDir.resolve("exports/1a2b/image-7f3a.jpg"))

    @Test
    fun aPhotoFromTheCameraIsServedByTheProvider() = assertServed(context.filesDir.resolve("captures/7f3a.jpg"))

    private fun assertServed(file: File) {
        // FileProvider matches roots with a '/' after the canonical path, which a Windows host never has
        assumeTrue(File.separatorChar == '/')
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(1))
        val uri = context.sharedFileUri(file.path)
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.files", uri.authority)
        assertEquals(file.name, uri.lastPathSegment)
    }
}
