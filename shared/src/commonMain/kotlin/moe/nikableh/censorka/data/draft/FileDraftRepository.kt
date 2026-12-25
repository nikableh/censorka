package moe.nikableh.censorka.data.draft

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import moe.nikableh.censorka.data.format.FormatException
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.id.IdGenerator
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.BufferedSink
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.Source
import okio.buffer
import okio.use

/**
 * Each draft is a folder in [AppPaths.draftsDir] named by its id, holding draft.json and the files of [DraftFiles]. A
 * damaged one stays where it is, since no other draft writes there.
 */
@Inject
class FileDraftRepository(
    private val fileSystem: FileSystem,
    paths: AppPaths,
    private val dispatchers: AppDispatchers,
    private val ids: IdGenerator,
) : DraftRepository {
    private val draftsDir: Path = paths.draftsDir.toPath()

    private val mutex = Mutex()

    // Set by the first use of a process, under the lock
    private var prepared = false

    // What each folder held when last read or written. Nothing else writes there, so only a damaged one is read again
    private val stored = MutableStateFlow<Map<DraftId, StoredDraft>>(emptyMap())

    override val drafts: Flow<List<StoredDraft>> =
        flow {
            locked { readFolders() }
            emitAll(stored.map { drafts -> drafts.values.sortedByDescending { it.savedAt } })
        }.distinctUntilChanged()

    override fun files(id: DraftId): DraftFiles = DraftFiles(folder(id).toString())

    override suspend fun load(id: DraftId): Draft? =
        locked {
            try {
                restoreLeftovers(id)
                readDraft(id)
            } catch (e: IOException) {
                null
            }
        }

    override suspend fun reread(id: DraftId): StoredDraft? = locked { refresh(id) }

    override suspend fun save(
        id: DraftId,
        draft: Draft,
    ): Boolean {
        val text =
            try {
                DraftCodec.encode(draft)
            } catch (e: SerializationException) {
                return false
            } catch (e: FormatException) {
                return false
            }
        return locked {
            succeeds {
                writeAtomically(draftFile(id)) { it.writeUtf8(text) }
                stored.update { it + (id to draft.stored(id)) }
            }
        }
    }

    /** Atomic like draft.json. */
    override suspend fun writeSource(
        id: DraftId,
        source: Source,
    ): Boolean = source.use { input -> locked { succeeds { writeAtomically(sourceFile(id)) { it.writeAll(input) } } } }

    /** Atomic too, so a file that is there is whole. */
    override suspend fun writeImage(
        id: DraftId,
        image: ImageId,
        source: Source,
    ): Boolean =
        source.use { input ->
            locked {
                // The draft may have been discarded while the image was on its way
                succeeds {
                    if (!fileSystem.exists(sourceFile(id))) throw IOException("No draft ${id.value}")
                    writeAtomically(imageFile(id, image)) { it.writeAll(input) }
                }
            }
        }

    override suspend fun deleteImage(
        id: DraftId,
        image: ImageId,
    ) {
        // One that stays goes with the draft
        locked { succeeds { fileSystem.delete(imageFile(id, image), mustExist = false) } }
    }

    override suspend fun discard(id: DraftId): Boolean =
        locked {
            val deleted = succeeds { fileSystem.deleteRecursively(folder(id), mustExist = false) }
            if (deleted) stored.update { it - id } else refresh(id)
            deleted
        }

    private fun folder(id: DraftId): Path = draftsDir / id.value

    private fun draftFile(id: DraftId): Path = folder(id) / DRAFT_FILE

    private fun sourceFile(id: DraftId): Path = files(id).sourcePath.toPath()

    private fun imageFile(
        id: DraftId,
        image: ImageId,
    ): Path = files(id).imagePath(image).toPath()

    private suspend fun <T> locked(block: () -> T): T =
        withContext(dispatchers.io) {
            mutex.withLock {
                if (!prepared) prepare()
                prepared = true
                block()
            }
        }

    private inline fun succeeds(block: () -> Unit): Boolean =
        try {
            block()
            true
        } catch (e: IOException) {
            false
        }

    /**
     * Runs before anything of this process is written. It moves the one draft that earlier versions kept, and the damaged
     * one beside it, in among the others, and deletes a folder with no draft.json, which is an image whose opening was cut
     * short.
     */
    private fun prepare() {
        val parent = draftsDir.parent ?: return
        for (name in listOf(SINGLE_DRAFT_DIR, SINGLE_DAMAGED_DIR)) {
            succeeds {
                if (fileSystem.exists(parent / name)) {
                    fileSystem.createDirectories(draftsDir)
                    fileSystem.atomicMove(parent / name, folder(DraftId(ids.newId())))
                }
            }
        }
        for (id in folders()) {
            succeeds {
                restoreLeftovers(id)
                if (!fileSystem.exists(draftFile(id))) fileSystem.deleteRecursively(folder(id))
            }
        }
    }

    private fun folders(): List<DraftId> = fileSystem.listOrNull(draftsDir).orEmpty().map { DraftId(it.name) }

    private fun readFolders() {
        for (id in folders()) if (stored.value[id] !is StoredDraft.Restorable) refresh(id)
    }

    /** Reads [id] into [stored]. A folder with no draft.json is an image that is being opened, not a draft. */
    private fun refresh(id: DraftId): StoredDraft? {
        val read =
            try {
                restoreLeftovers(id)
                if (!fileSystem.exists(draftFile(id))) null else readDraft(id)?.stored(id) ?: StoredDraft.Damaged(id, savedAt(id))
            } catch (e: IOException) {
                // A failed read says nothing about the draft. The next collection reads it again
                StoredDraft.Damaged(id, savedAt = 0)
            }
        stored.update { if (read == null) it - id else it + (id to read) }
        return read
    }

    private fun Draft.stored(id: DraftId) = StoredDraft.Restorable(id, savedAt(id), history.document, source.takenHere)

    private fun savedAt(id: DraftId): Long = fileSystem.metadata(draftFile(id)).lastModifiedAtMillis ?: 0

    /**
     * Throws when draft.json cannot be read. Null means it was read in full and does not decode, or that the source or the
     * file of an added image is gone, which leaves a draft no render can draw.
     */
    private fun readDraft(id: DraftId): Draft? {
        if (!fileSystem.exists(sourceFile(id))) return null
        return DraftCodec
            .decode(fileSystem.read(draftFile(id)) { readUtf8() })
            ?.takeIf { draft -> draft.addedImages().all { fileSystem.exists(imageFile(id, it)) } }
    }

    private fun Draft.addedImages(): Set<ImageId> =
        history.steps
            .flatMap { it.document.layers }
            .mapNotNullTo(mutableSetOf()) { (it.shape as? LayerShape.Image)?.id }

    /** Puts back a file that a crash inside the [move] fallback left only under its ".old" name. */
    private fun restoreLeftovers(id: DraftId) {
        for (target in listOf(draftFile(id), sourceFile(id))) {
            val previous = target.parent!! / "${target.name}$OLD_SUFFIX"
            if (!fileSystem.exists(target) && fileSystem.exists(previous)) fileSystem.atomicMove(previous, target)
        }
    }

    private fun writeAtomically(
        target: Path,
        write: (BufferedSink) -> Unit,
    ) {
        val temp = target.parent!! / "${target.name}$TEMP_SUFFIX"
        try {
            fileSystem.createDirectories(target.parent!!)
            fileSystem.openReadWrite(temp, mustCreate = false, mustExist = false).use { handle ->
                handle.resize(0)
                handle.sink().buffer().use(write)
                // FileHandle.flush syncs to the disk, so a crash after the move cannot leave an empty target.
                handle.flush()
            }
            move(temp, target)
        } catch (e: IOException) {
            try {
                fileSystem.delete(temp, mustExist = false)
            } catch (cleanup: IOException) {
                e.addSuppressed(cleanup)
            }
            throw e
        }
    }

    private fun move(
        source: Path,
        target: Path,
    ) {
        try {
            fileSystem.atomicMove(source, target)
        } catch (e: IOException) {
            // Some file systems refuse to move over an existing file, as Okio documents for Windows. Android replaces
            // the target and never gets here. The old target is kept aside until the move lands, because the first
            // failure may have had another cause and deleting it outright would lose the previous draft.
            if (!fileSystem.exists(target) || !fileSystem.exists(source)) throw e
            val previous = target.parent!! / "${target.name}$OLD_SUFFIX"
            fileSystem.delete(previous, mustExist = false)
            fileSystem.atomicMove(target, previous)
            try {
                fileSystem.atomicMove(source, target)
            } catch (retry: IOException) {
                try {
                    fileSystem.atomicMove(previous, target)
                } catch (restore: IOException) {
                    retry.addSuppressed(restore)
                }
                throw retry
            }
            try {
                fileSystem.delete(previous)
            } catch (leftover: IOException) {
                // The new target is in place. The next fallback move deletes the leftover first.
            }
        }
    }

    private companion object {
        const val DRAFT_FILE = "draft.json"

        // Where versions up to 1.0.0 kept their only draft
        const val SINGLE_DRAFT_DIR = "draft"
        const val SINGLE_DAMAGED_DIR = "draft-damaged"

        const val TEMP_SUFFIX = ".tmp"
        const val OLD_SUFFIX = ".old"
    }
}
