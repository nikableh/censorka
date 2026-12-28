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
    val size: ImageSize = document.imageSize,
) : FlattenedImage {
    override val width: Int get() = size.width
    override val height: Int get() = size.height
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

class FakeImageResizer : ImageResizer {
    val failures = ArrayDeque<ExportFailure>()
    val resized = mutableListOf<FakeFlattenedImage>()

    override suspend fun resize(
        image: FlattenedImage,
        size: ImageSize,
    ): FlattenResult {
        check(image is FakeFlattenedImage && !image.closed)
        failures.removeFirstOrNull()?.let { return FlattenResult.Failed(it) }
        return FlattenResult.Flattened(FakeFlattenedImage(image.document, image.keepHdr, size).also { resized += it })
    }
}

/** [cache] learns how long each file is, from [length]. */
class FakePhotoEncoder(
    private val cache: FakeExportCache? = null,
    private val length: (ImageSize) -> Long = { FakeExportCache.LENGTH },
) : PhotoEncoder {
    data class Call(
        val document: Document,
        val format: ExportFormat,
        val quality: Int,
        val outputPath: String,
        val size: ImageSize = document.imageSize,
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
        calls += Call((image as FakeFlattenedImage).document, format, quality, outputPath, image.size)
        failures.removeFirstOrNull()?.let { return EncodeResult.Failed(it) }
        cache?.lengths?.put(outputPath, length(image.size))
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

/** Has [source] for every draft, and notes what was added to which file. Each write makes the file in [cache] [length] longer. */
class FakeExportMetadata(
    var source: PhotoMetadata? = PhotoMetadata(),
    private val cache: FakeExportCache? = null,
    private val length: Long = 0,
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
        cache?.lengths?.let { it[path] = (it[path] ?: 0) + length }
        return true
    }
}

class FakeExportCache : ExportCache {
    val files = mutableSetOf<String>()

    /** The files that are not [LENGTH] bytes long. */
    val lengths = mutableMapOf<String, Long>()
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

    override suspend fun size(path: String): Long? = if (path in files) lengths[path] ?: LENGTH else null

    override suspend fun delete(path: String) {
        files -= path
    }

    override suspend fun clear(): Boolean {
        clears++
        files.clear()
        return true
    }

    companion object {
        const val LENGTH = 1000L
    }
}
