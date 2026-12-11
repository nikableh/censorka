package moe.nikableh.censorka.data.draft

import okio.FileHandle
import okio.FileMetadata
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.IOException
import okio.Path
import okio.Source

/** Passes through to [delegate] and fails the chosen operations the way a full disk or a dying process would. */
class FailingFileSystem(
    delegate: FileSystem,
) : ForwardingFileSystem(delegate) {
    /** Writes this many bytes of each opened file, then throws. */
    var failWritesAfterBytes: Long? = null
    var failFlush: Boolean = false
    var failMove: Boolean = false

    /** Fails only moves of a finished temp file, so moving the old target aside still works. */
    var failMoveFromTemp: Boolean = false
    var failDelete: Boolean = false

    /** Refuses to move over an existing file, as Okio documents for Windows. */
    var refuseMoveOverExisting: Boolean = false

    /** Opening any file for reading throws, while existence checks still pass through. */
    var failReads: Boolean = false

    /** Existence and metadata checks throw instead of answering. */
    var failMetadata: Boolean = false

    override fun metadataOrNull(path: Path): FileMetadata? {
        if (failMetadata) throw IOException("Metadata failed")
        return super.metadataOrNull(path)
    }

    override fun source(file: Path): Source {
        if (failReads) throw IOException("Read failed")
        return super.source(file)
    }

    override fun openReadOnly(file: Path): FileHandle {
        if (failReads) throw IOException("Read failed")
        return super.openReadOnly(file)
    }

    override fun openReadWrite(
        file: Path,
        mustCreate: Boolean,
        mustExist: Boolean,
    ): FileHandle = FailingFileHandle(super.openReadWrite(file, mustCreate, mustExist))

    override fun atomicMove(
        source: Path,
        target: Path,
    ) {
        if (failMove) throw IOException("Move failed")
        if (failMoveFromTemp && source.name.endsWith(".tmp")) throw IOException("Move failed")
        if (refuseMoveOverExisting && exists(target)) throw IOException("Target exists")
        super.atomicMove(source, target)
    }

    override fun delete(
        path: Path,
        mustExist: Boolean,
    ) {
        if (failDelete) throw IOException("Delete failed")
        super.delete(path, mustExist)
    }

    private inner class FailingFileHandle(
        private val delegate: FileHandle,
    ) : FileHandle(delegate.readWrite) {
        private var written = 0L

        override fun protectedWrite(
            fileOffset: Long,
            array: ByteArray,
            arrayOffset: Int,
            byteCount: Int,
        ) {
            val limit = failWritesAfterBytes
            if (limit != null && written + byteCount > limit) {
                val partial = (limit - written).toInt().coerceAtLeast(0)
                delegate.write(fileOffset, array, arrayOffset, partial)
                written += partial
                throw IOException("Disk full")
            }
            delegate.write(fileOffset, array, arrayOffset, byteCount)
            written += byteCount
        }

        override fun protectedRead(
            fileOffset: Long,
            array: ByteArray,
            arrayOffset: Int,
            byteCount: Int,
        ): Int = delegate.read(fileOffset, array, arrayOffset, byteCount)

        override fun protectedFlush() {
            if (failFlush) throw IOException("Sync failed")
            delegate.flush()
        }

        override fun protectedResize(size: Long) = delegate.resize(size)

        override fun protectedSize(): Long = delegate.size()

        override fun protectedClose() = delegate.close()
    }
}
