package moe.nikableh.censorka.data.font

import kotlinx.coroutines.Dispatchers
import moe.nikableh.censorka.data.image.FakeSourceImporter
import moe.nikableh.censorka.data.image.SourceImporter
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.render.FakeTextPainter
import moe.nikableh.censorka.domain.render.TextPainter
import moe.nikableh.censorka.domain.text.FontLibrary
import moe.nikableh.censorka.domain.text.FontTraits
import moe.nikableh.censorka.domain.text.FontWeights
import moe.nikableh.censorka.domain.text.OfferedFont
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

internal val fontPaths = AppPaths("/settings.json", "/draft", "/exports", "/captures", "/fonts", "/crash.txt")

/** A phone with a "Latin" and a "Symbols" family, which draws every added file but one that is [undrawable]. */
class FakeFontLibrary(
    private val fileSystem: FileSystem = FakeFileSystem(),
) : FontLibrary {
    var undrawable = false

    private val oneWeight = FontTraits(FontWeights.Steps(listOf(400)))

    override suspend fun phone(words: String): List<OfferedFont> =
        listOf("Symbols", "Latin").map { OfferedFont(TextFont.Phone(it), oneWeight, covers = it == "Latin") }

    fun traits(font: TextFont): FontTraits? =
        when (font) {
            is TextFont.Added -> oneWeight.takeIf { fileSystem.exists(AddedFontFiles(fontPaths).path(font.name).toPath()) }
            else -> FakeTextPainter.traits(font)
        }

    override suspend fun read(font: TextFont): FontTraits? = traits(font)

    override suspend fun draws(path: String): Boolean = !undrawable

    override fun forget(font: TextFont.Added) = Unit

    /** Draws as [FakeTextPainter], with these fonts. */
    val painter: TextPainter =
        object : TextPainter by FakeTextPainter {
            override fun traits(font: TextFont): FontTraits? = this@FakeFontLibrary.traits(font)
        }
}

fun fakeFontShelf(
    fileSystem: FileSystem = FakeFileSystem(),
    library: FakeFontLibrary = FakeFontLibrary(fileSystem),
    importer: SourceImporter = FakeSourceImporter(),
) = FontShelf(
    AddedFontFiles(fontPaths),
    fontPaths,
    fileSystem,
    importer,
    library,
    AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined),
)
