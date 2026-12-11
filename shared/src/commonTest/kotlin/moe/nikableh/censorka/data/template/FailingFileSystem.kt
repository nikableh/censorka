package moe.nikableh.censorka.data.template

import okio.FileHandle
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.IOException
import okio.Path

/** Passes everything to [delegate] and fails on cue, to test what a failed write leaves behind. */
class FailingFileSystem(
    delegate: FileSystem,
) : ForwardingFileSystem(delegate) {
    /** The next file handle writes half of what it is given, then throws. */
    var tearNextWrite = false

    /** Every move throws. */
    var failMoves = false

    var moves = 0
        private set

    private val plan = ArrayDeque<Boolean>()

    /** The next moves fail where [pattern] is true and pass where it is false, one entry per move. */
    fun planMoves(vararg pattern: Boolean) {
        plan.clear()
        plan.addAll(pattern.toList())
    }

    override fun openReadWrite(
        file: Path,
        mustCreate: Boolean,
        mustExist: Boolean,
    ): FileHandle {
        val handle = super.openReadWrite(file, mustCreate, mustExist)
        if (!tearNextWrite) return handle
        tearNextWrite = false
        return TornFileHandle(handle)
    }

    override fun atomicMove(
        source: Path,
        target: Path,
    ) {
        moves++
        val planned = plan.removeFirstOrNull() ?: false
        if (failMoves || planned) throw IOException("Move failed")
        super.atomicMove(source, target)
    }
}

private class TornFileHandle(
    private val delegate: FileHandle,
) : FileHandle(readWrite = true) {
    override fun protectedWrite(
        fileOffset: Long,
        array: ByteArray,
        arrayOffset: Int,
        byteCount: Int,
    ) {
        delegate.write(fileOffset, array, arrayOffset, byteCount / 2)
        delegate.flush()
        throw IOException("Disk full")
    }

    override fun protectedRead(
        fileOffset: Long,
        array: ByteArray,
        arrayOffset: Int,
        byteCount: Int,
    ): Int = delegate.read(fileOffset, array, arrayOffset, byteCount)

    override fun protectedSize(): Long = delegate.size()

    override fun protectedResize(size: Long) = delegate.resize(size)

    override fun protectedFlush() = delegate.flush()

    override fun protectedClose() = delegate.close()
}
