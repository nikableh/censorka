package moe.nikableh.censorka.data.draft

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.draft.Draft
import okio.ByteString
import okio.Source
import okio.buffer
import okio.use

class FakeDraftRepository(
    initial: DraftStatus = DraftStatus.None,
) : DraftRepository {
    /** Each save waits for the next gate in line, if there is one. */
    val gates = ArrayDeque<CompletableDeferred<Unit>>()

    /** Each save returns the next result in line, or true when none is left. */
    val results = ArrayDeque<Boolean>()

    /** Makes discard and dismissDamaged fail. */
    var failDeletes = false

    /** The next discard waits for this, if set. */
    var discardGate: CompletableDeferred<Unit>? = null

    val saved = mutableListOf<Draft>()
    var activeWrites = 0
        private set
    var mostActiveWrites = 0
        private set

    /** Makes writeSource fail. */
    var failSourceWrites = false

    /** The bytes of the last source written, until a discard. */
    var sourceBytes: ByteString? = null
        private set

    private val draft = MutableStateFlow<Draft?>(null)
    val state = MutableStateFlow(initial)

    override val status: Flow<DraftStatus> = state

    override val sourcePath: String = "/draft/source"

    override suspend fun load(): Draft? = draft.value

    override suspend fun writeSource(source: Source): Boolean =
        source.buffer().use {
            val bytes = it.readByteString()
            if (failSourceWrites) return false
            sourceBytes = bytes
            true
        }

    /** The bytes of every added image, until a delete. */
    val images = mutableMapOf<ImageId, ByteString>()

    /** Each image written waits for this, if set. */
    var imageGate: CompletableDeferred<Unit>? = null

    /** Makes writeImage fail. */
    var failImageWrites = false

    override fun imagePath(id: ImageId): String = "/draft/images/${id.value}"

    override suspend fun writeImage(
        id: ImageId,
        source: Source,
    ): Boolean =
        source.buffer().use {
            val bytes = it.readByteString()
            imageGate?.await()
            if (failImageWrites) return false
            images[id] = bytes
            true
        }

    override suspend fun deleteImage(id: ImageId) {
        images -= id
    }

    override suspend fun save(draft: Draft): Boolean {
        activeWrites++
        mostActiveWrites = maxOf(mostActiveWrites, activeWrites)
        try {
            gates.removeFirstOrNull()?.await()
            val result = results.removeFirstOrNull() ?: true
            if (result) {
                saved += draft
                this.draft.value = draft
                state.value = DraftStatus.Restorable(draft.history.document.layers.size)
            }
            return result
        } finally {
            activeWrites--
        }
    }

    override suspend fun discard(): Boolean {
        discardGate?.also { discardGate = null }?.await()
        if (failDeletes) return false
        draft.value = null
        sourceBytes = null
        images.clear()
        state.value = DraftStatus.None
        return true
    }

    override suspend fun dismissDamaged(): Boolean {
        if (failDeletes) return false
        if (state.value == DraftStatus.Damaged) state.value = DraftStatus.None
        return true
    }
}
