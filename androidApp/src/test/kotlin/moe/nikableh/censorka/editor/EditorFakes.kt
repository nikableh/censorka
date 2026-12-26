package moe.nikableh.censorka.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.StoredDraft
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
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.draft.DraftId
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

val DRAFT_ID = DraftId("draft")

/** Keeps the draft in memory, as the editor's Compose tests need it. */
class MemoryDraftRepository(
    draft: Draft?,
) : DraftRepository {
    val draft = MutableStateFlow(draft)

    override val drafts: Flow<List<StoredDraft>> = MutableStateFlow(emptyList())

    override fun files(id: DraftId) = DraftFiles("/drafts/${id.value}")

    override suspend fun load(id: DraftId): Draft? = draft.value

    override suspend fun reread(id: DraftId): StoredDraft? = null

    override suspend fun writeSource(
        id: DraftId,
        source: Source,
    ): Boolean = true

    override suspend fun save(
        id: DraftId,
        draft: Draft,
    ): Boolean {
        this.draft.value = draft
        return true
    }

    override suspend fun discard(id: DraftId): Boolean {
        draft.value = null
        return true
    }

    override suspend fun writeImage(
        id: DraftId,
        image: ImageId,
        source: Source,
    ): Boolean = true

    override suspend fun deleteImage(
        id: DraftId,
        image: ImageId,
    ) = Unit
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

            override suspend fun hasGainMap(path: String) = false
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
