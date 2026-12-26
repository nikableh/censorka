package moe.nikableh.censorka.data.export

import kotlinx.coroutines.CompletableDeferred
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.metadata.PhotoMetadata

class FakeFlattenedImage(
    val document: Document,
    val keepHdr: Boolean = false,
) : FlattenedImage {
    override val width: Int get() = document.imageSize.width
    override val height: Int get() = document.imageSize.height
    var closed = false
        private set

    override fun close() {
        closed = true
    }
}

class FakeExportFlattener : ExportFlattener {
    /** Each flatten returns the next failure in line, or flattens when none is left. */
    val failures = ArrayDeque<ExportFailure>()

    /** Each flatten throws the next exception in line first. */
    val throws = ArrayDeque<Throwable>()
    val flattened = mutableListOf<FakeFlattenedImage>()

    override suspend fun flatten(
        document: Document,
        files: DraftFiles,
        keepHdr: Boolean,
    ): FlattenResult {
        throws.removeFirstOrNull()?.let { throw it }
        failures.removeFirstOrNull()?.let { return FlattenResult.Failed(it) }
        return FlattenResult.Flattened(FakeFlattenedImage(document, keepHdr).also { flattened += it })
    }
}

class FakePhotoEncoder : PhotoEncoder {
    data class Call(
        val document: Document,
        val format: ExportFormat,
        val quality: Int,
        val outputPath: String,
    )

    val calls = mutableListOf<Call>()
    val failures = ArrayDeque<ExportFailure>()

    /** Each encode waits for the next gate in line, if there is one. */
    val gates = ArrayDeque<CompletableDeferred<Unit>>()

    override suspend fun encode(
        image: FlattenedImage,
        format: ExportFormat,
        quality: Int,
        outputPath: String,
    ): EncodeResult {
        gates.removeFirstOrNull()?.await()
        calls += Call((image as FakeFlattenedImage).document, format, quality, outputPath)
        failures.removeFirstOrNull()?.let { return EncodeResult.Failed(it) }
        return EncodeResult.Encoded
    }
}

/** Saves everything, unless [results] says otherwise. */
class FakePhotoSaver : PhotoSaver {
    val requests = mutableListOf<SaveRequest>()

    /** Each save returns the next result in line first. */
    val results = ArrayDeque<SaveResult>()

    override suspend fun save(request: SaveRequest): SaveResult {
        requests += request
        return results.removeFirstOrNull() ?: SaveResult.Saved("content://media/album/${request.displayName}")
    }
}

/** Has [source] for every draft, and notes what was added to which file. */
class FakeExportMetadata(
    var source: PhotoMetadata? = PhotoMetadata(),
) : ExportMetadata {
    val written = mutableListOf<String>()
    var failWrites = false

    override suspend fun read(files: DraftFiles): PhotoMetadata? = source

    override suspend fun write(
        metadata: PhotoMetadata,
        path: String,
        format: ExportFormat,
        size: ImageSize,
    ): Boolean {
        if (failWrites) return false
        written += path
        return true
    }
}

class FakeExportCache : ExportCache {
    val files = mutableSetOf<String>()
    var clears = 0
        private set
    var failNewFiles = false
    private var next = 1

    override suspend fun newFile(fileName: String): String? {
        if (failNewFiles) return null
        return "/cache/exports/${next++}/$fileName".also { files += it }
    }

    override suspend fun copy(
        from: String,
        to: String,
    ): Boolean = from in files

    override suspend fun delete(path: String) {
        files -= path
    }

    override suspend fun clear(): Boolean {
        clears++
        files.clear()
        return true
    }
}
