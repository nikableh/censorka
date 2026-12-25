package moe.nikableh.censorka.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.data.font.AddedFontFiles
import moe.nikableh.censorka.data.font.FontShelf
import moe.nikableh.censorka.data.image.ImageAdder
import moe.nikableh.censorka.data.image.ImportedSource
import moe.nikableh.censorka.data.image.PhotoDecoder
import moe.nikableh.censorka.data.image.SourceImporter
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.text.FontLibrary
import moe.nikableh.censorka.domain.text.FontTraits
import moe.nikableh.censorka.domain.text.OfferedFont
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.Buffer
import okio.FileSystem
import okio.Source

/** Keeps the draft in memory, as the editor's Compose tests need it. */
class MemoryDraftRepository(
    draft: Draft?,
) : DraftRepository {
    val draft = MutableStateFlow(draft)

    override val status: Flow<DraftStatus> = MutableStateFlow(DraftStatus.None)
    override val sourcePath: String = "/draft/source"

    override suspend fun load(): Draft? = draft.value

    override suspend fun writeSource(source: Source): Boolean = true

    override suspend fun save(draft: Draft): Boolean {
        this.draft.value = draft
        return true
    }

    override suspend fun discard(): Boolean {
        draft.value = null
        return true
    }

    override fun imagePath(id: ImageId): String = "/draft/images/${id.value}"

    override suspend fun writeImage(
        id: ImageId,
        source: Source,
    ): Boolean = true

    override suspend fun deleteImage(id: ImageId) = Unit

    override suspend fun dismissDamaged(): Boolean = true
}

class MemorySettingsRepository : SettingsRepository {
    private val state = MutableStateFlow(Settings())

    override val settings: Flow<Settings> = state

    override suspend fun update(transform: (Settings) -> Settings): Boolean {
        state.value = transform(state.value)
        return true
    }
}

/** Every content URI opens as an image of [size]. */
fun memoryImageAdder(
    drafts: DraftRepository,
    size: ImageSize,
): ImageAdder {
    val importer =
        object : SourceImporter {
            override suspend fun open(uri: String) = ImportedSource(SourceInfo("image/png"), Buffer())
        }
    val decoder =
        object : PhotoDecoder {
            override suspend fun readSize(path: String) = size
        }
    var ids = 0
    return ImageAdder(importer, decoder, drafts) { "image-${++ids}" }
}

/** No phone and no added fonts, for a document whose texts are never set. */
fun memoryFontShelf(): FontShelf {
    val library =
        object : FontLibrary {
            override suspend fun phone(words: String) = emptyList<OfferedFont>()

            override suspend fun read(font: TextFont): FontTraits? = null

            override suspend fun draws(path: String) = false

            override fun forget(font: TextFont.Added) = Unit
        }
    val paths = AppPaths("/settings.json", "/draft", "/exports", "/captures", "/no-fonts", "/crash.txt")
    val importer =
        object : SourceImporter {
            override suspend fun open(uri: String): ImportedSource? = null
        }
    val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined)
    return FontShelf(AddedFontFiles(paths), paths, FileSystem.SYSTEM, importer, library, dispatchers)
}
