package moe.nikableh.censorka.data.draft

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.draft.DraftId
import okio.ByteString
import okio.Source
import okio.buffer
import okio.use

/** The draft of a test that needs only one. */
val DRAFT_ID = DraftId("draft")

class FakeDraftRepository : DraftRepository {
    /** Each save waits for the next gate in line, if there is one. */
    val gates = ArrayDeque<CompletableDeferred<Unit>>()

    /** Each save returns the next result in line, or true when none is left. */
    val results = ArrayDeque<Boolean>()

    /** Makes discard fail. */
    var failDeletes = false

    /** The next discard waits for this, if set. */
    var discardGate: CompletableDeferred<Unit>? = null

    /** Every draft written, whichever it was. */
    val saved = mutableListOf<Draft>()
    var activeWrites = 0
        private set
    var mostActiveWrites = 0
        private set

    /** Makes writeSource fail. */
    var failSourceWrites = false

    /** The bytes of each source written, until a discard. */
    val sources = mutableMapOf<DraftId, ByteString>()

    /** The bytes of every added image, until a delete. */
    val images = mutableMapOf<ImageId, ByteString>()

    /** Each image written waits for this, if set. */
    var imageGate: CompletableDeferred<Unit>? = null

    /** Makes writeImage fail. */
    var failImageWrites = false

    /** What the next reread finds, for a read error that passed. */
    var readsAgainAs: StoredDraft? = null

    private val contents = mutableMapOf<DraftId, Draft>()
    private val stored = MutableStateFlow<Map<DraftId, StoredDraft>>(emptyMap())
    private var clock = 0L

    /** What the start screen would list, the last written first. */
    val listed: List<StoredDraft> get() = stored.value.values.sortedByDescending { it.savedAt }

    override val drafts: Flow<List<StoredDraft>> = stored.map { listed }

    /** Keeps a draft that does not read. */
    fun damage(id: DraftId = DRAFT_ID) {
        contents -= id
        stored.update { it + (id to StoredDraft.Damaged(id, ++clock)) }
    }

    override fun files(id: DraftId) = DraftFiles("/drafts/${id.value}")

    override suspend fun load(id: DraftId): Draft? = contents[id]

    /** The one draft of a test that keeps no more than one, whatever its id. */
    fun load(): Draft? = contents.values.singleOrNull()

    override suspend fun reread(id: DraftId): StoredDraft? {
        readsAgainAs?.let { draft -> stored.update { it + (id to draft) } }
        return stored.value[id]
    }

    override suspend fun writeSource(
        id: DraftId,
        source: Source,
    ): Boolean =
        source.buffer().use {
            val bytes = it.readByteString()
            if (failSourceWrites) return false
            sources[id] = bytes
            true
        }

    override suspend fun writeImage(
        id: DraftId,
        image: ImageId,
        source: Source,
    ): Boolean =
        source.buffer().use {
            val bytes = it.readByteString()
            imageGate?.await()
            if (failImageWrites) return false
            images[image] = bytes
            true
        }

    override suspend fun deleteImage(
        id: DraftId,
        image: ImageId,
    ) {
        images -= image
    }

    suspend fun save(draft: Draft): Boolean = save(DRAFT_ID, draft)

    override suspend fun save(
        id: DraftId,
        draft: Draft,
    ): Boolean {
        activeWrites++
        mostActiveWrites = maxOf(mostActiveWrites, activeWrites)
        try {
            gates.removeFirstOrNull()?.await()
            val result = results.removeFirstOrNull() ?: true
            if (result) {
                saved += draft
                contents[id] = draft
                stored.update { it + (id to StoredDraft.Restorable(id, ++clock, draft.history.document, draft.source.takenHere)) }
            }
            return result
        } finally {
            activeWrites--
        }
    }

    override suspend fun discard(id: DraftId): Boolean {
        discardGate?.also { discardGate = null }?.await()
        if (failDeletes) return false
        contents -= id
        sources -= id
        images.clear()
        stored.update { it - id }
        return true
    }
}
