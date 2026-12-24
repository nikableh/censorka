package moe.nikableh.censorka.data.draft

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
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
import moe.nikableh.censorka.domain.render.ImageFiles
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
 * The draft is the folder [AppPaths.draftDir] holding draft.json, the source copy named "source" and the files of added
 * images, see [DraftImageFiles]. A damaged draft is moved whole to the sibling folder "draft-damaged".
 */
@Inject
class FileDraftRepository(
    private val fileSystem: FileSystem,
    paths: AppPaths,
    private val dispatchers: AppDispatchers,
) : DraftRepository,
    ImageFiles by DraftImageFiles(paths) {
    private val draftDir: Path = paths.draftDir.toPath()
    private val damagedDir: Path = draftDir.parent?.div(DAMAGED_DIR) ?: DAMAGED_DIR.toPath()
    private val draftFile: Path = draftDir / DRAFT_FILE
    private val sourceFile: Path = draftDir / SOURCE_FILE

    override val sourcePath: String = sourceFile.toString()

    // Status reads may move the folder aside, so they take the same lock as writes.
    private val mutex = Mutex()
    private val changes = MutableStateFlow(0L)

    override val status: Flow<DraftStatus> =
        changes
            .map {
                locked {
                    try {
                        readStatus()
                    } catch (e: IOException) {
                        // A failed read says nothing about the draft, so nothing moves and the next collection reads again
                        DraftStatus.Damaged
                    }
                }
            }.distinctUntilChanged()

    override suspend fun load(): Draft? =
        locked {
            try {
                restoreLeftovers()
                if (fileSystem.exists(sourceFile)) readDraft() else null
            } catch (e: IOException) {
                null
            }
        }

    override suspend fun save(draft: Draft): Boolean {
        val text =
            try {
                DraftCodec.encode(draft)
            } catch (e: SerializationException) {
                return false
            } catch (e: FormatException) {
                return false
            }
        return change { writeAtomically(draftFile) { it.writeUtf8(text) } }
    }

    /** Atomic like draft.json. */
    override suspend fun writeSource(source: Source): Boolean =
        source.use { input -> change { writeAtomically(sourceFile) { it.writeAll(input) } } }

    /** Atomic too, so a file that is there is whole. */
    override suspend fun writeImage(
        id: ImageId,
        source: Source,
    ): Boolean =
        source.use { input ->
            locked {
                try {
                    // The draft may have been discarded while the image was on its way
                    if (fileSystem.exists(sourceFile)) {
                        writeAtomically(imagePath(id).toPath()) { it.writeAll(input) }
                        true
                    } else {
                        false
                    }
                } catch (e: IOException) {
                    false
                }
            }
        }

    override suspend fun deleteImage(id: ImageId) =
        locked {
            try {
                fileSystem.delete(imagePath(id).toPath(), mustExist = false)
            } catch (e: IOException) {
                // It goes with the draft
            }
        }

    override suspend fun discard(): Boolean = change { fileSystem.deleteRecursively(draftDir, mustExist = false) }

    override suspend fun dismissDamaged(): Boolean = change { fileSystem.deleteRecursively(damagedDir, mustExist = false) }

    private suspend fun <T> locked(block: () -> T): T = withContext(dispatchers.io) { mutex.withLock { block() } }

    private suspend fun change(block: () -> Unit): Boolean {
        val written =
            locked {
                try {
                    block()
                    true
                } catch (e: IOException) {
                    false
                }
            }
        changes.update { it + 1 }
        return written
    }

    /**
     * Throws when draft.json cannot be read. Null means it was read in full and does not decode, or that the file of an
     * added image is gone, which leaves layers no render can draw.
     */
    private fun readDraft(): Draft? =
        DraftCodec
            .decode(fileSystem.read(draftFile) { readUtf8() })
            ?.takeIf { draft -> draft.addedImages().all { fileSystem.exists(imagePath(it).toPath()) } }

    private fun Draft.addedImages(): Set<ImageId> =
        history.steps
            .flatMap { it.document.layers }
            .mapNotNullTo(mutableSetOf()) { (it.shape as? LayerShape.Image)?.id }

    /** Puts back a file that a crash inside the [move] fallback left only under its ".old" name. */
    private fun restoreLeftovers() {
        for (target in listOf(draftFile, sourceFile)) {
            val previous = target.parent!! / "${target.name}$OLD_SUFFIX"
            if (!fileSystem.exists(target) && fileSystem.exists(previous)) fileSystem.atomicMove(previous, target)
        }
    }

    private fun readStatus(): DraftStatus {
        restoreLeftovers()
        val hasDraftFile = fileSystem.exists(draftFile)
        val hasSource = fileSystem.exists(sourceFile)
        if (!hasDraftFile) {
            // A folder holding only the source is an image opened before its first autosave, not a damaged draft.
            return if (fileSystem.exists(damagedDir)) DraftStatus.Damaged else DraftStatus.None
        }
        val draft = if (hasSource) readDraft() else null
        if (draft != null) return DraftStatus.Restorable(draft.history.document.layers.size)
        try {
            fileSystem.deleteRecursively(damagedDir, mustExist = false)
            fileSystem.atomicMove(draftDir, damagedDir)
        } catch (e: IOException) {
            // The draft stays where it is and the next read tries again. It is damaged either way.
        }
        return DraftStatus.Damaged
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
        const val SOURCE_FILE = "source"
        const val DAMAGED_DIR = "draft-damaged"
        const val TEMP_SUFFIX = ".tmp"
        const val OLD_SUFFIX = ".old"
    }
}
