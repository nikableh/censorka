package moe.nikableh.censorka.editor

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.StoredDraft
import moe.nikableh.censorka.data.image.ImageAdder
import moe.nikableh.censorka.data.image.ImportedSource
import moe.nikableh.censorka.data.image.PhotoDecoder
import moe.nikableh.censorka.data.image.SourceImporter
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.settings.Settings
import okio.Buffer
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
        }
    var ids = 0
    return ImageAdder(importer, decoder, drafts) { "image-${++ids}" }
}
