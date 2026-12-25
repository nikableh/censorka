package moe.nikableh.censorka.data.font

import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.data.image.FakeSourceImporter
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.text.namedFont
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FontShelfTest {
    private val fileSystem = FakeFileSystem()
    private val library = FakeFontLibrary(fileSystem)
    private val importer =
        FakeSourceImporter(
            mutableMapOf(
                "content://b" to namedFont("beta").toByteString(),
                "content://a" to namedFont("Alpha").toByteString(),
                "content://text" to "Not a font at all".encodeUtf8(),
            ),
        )
    private val shelf = fakeFontShelf(fileSystem, library, importer)
    private val alpha = TextFont.Added("Alpha")

    private fun files() = fileSystem.listOrNull(fontPaths.fontsDir.toPath()).orEmpty()

    @Test
    fun addedFontsAreListedByTheNameTheyGiveThemselves() =
        runTest {
            assertEquals(emptyList(), shelf.added())
            assertEquals(AddFontResult.Added(TextFont.Added("beta")), shelf.add("content://b"))
            assertEquals(AddFontResult.Added(alpha), shelf.add("content://a"))
            assertEquals(AddFontResult.Added(alpha), shelf.add("content://a"))
            assertEquals(listOf(alpha, TextFont.Added("beta")), shelf.added().map { it.font })
            assertEquals(2, files().size)
        }

    @Test
    fun aFileThatIsNoUseIsRefusedAndNotKept() =
        runTest {
            assertEquals(AddFontResult.Failed(FontFailure.NotAFont), shelf.add("content://text"))
            assertEquals(AddFontResult.Failed(FontFailure.NotCopied), shelf.add("content://gone"))
            library.undrawable = true
            assertEquals(AddFontResult.Failed(FontFailure.NotDrawable), shelf.add("content://a"))
            assertEquals(emptyList(), files())
        }

    @Test
    fun aRemovedFontIsGone() =
        runTest {
            shelf.add("content://a")
            assertTrue(shelf.has(alpha))
            assertTrue(shelf.remove(alpha))
            assertFalse(shelf.has(alpha))
            assertEquals(emptyList(), shelf.added())
        }
}
