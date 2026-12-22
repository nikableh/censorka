package moe.nikableh.censorka.export

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.shell.sharedFileUri
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Share and Copy hand out files from the folder `CensorkaApplication` gives the export cache. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExportFileProviderTest {
    @Test
    fun theExportCacheIsServedByTheProvider() {
        // FileProvider matches roots with a '/' after the canonical path, which a Windows host never has
        assumeTrue(File.separatorChar == '/')
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.cacheDir.resolve("exports/1a2b/image-7f3a.jpg")
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(1))
        val uri = context.sharedFileUri(file.path)
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.files", uri.authority)
        assertEquals("image-7f3a.jpg", uri.lastPathSegment)
    }
}
