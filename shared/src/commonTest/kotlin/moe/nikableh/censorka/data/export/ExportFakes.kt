package moe.nikableh.censorka.data.export

import kotlinx.coroutines.CompletableDeferred
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.settings.SaveTarget

class FakeFlattenedImage(
    val document: Document,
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
        sourcePath: String,
    ): FlattenResult {
        throws.removeFirstOrNull()?.let { throw it }
        failures.removeFirstOrNull()?.let { return FlattenResult.Failed(it) }
        return FlattenResult.Flattened(FakeFlattenedImage(document).also { flattened += it })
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

/**
 * Saves by target the way the platform saver is meant to: Album always works, Same folder works when the source has
 * a folder and falls back otherwise, Overwrite asks for consent until [consentGiven].
 */
class FakePhotoSaver(
    var access: SourceAccess = SourceAccess(folder = "DCIM/Camera", canOverwrite = true),
) : PhotoSaver {
    val requests = mutableListOf<SaveRequest>()

    /** Each save returns the next result in line instead of the rule above. */
    val results = ArrayDeque<SaveResult>()

    /** Overwrite asks for consent while this is false. */
    var consentGiven = false
    var accessQueries = 0
        private set

    override suspend fun access(source: SourceInfo): SourceAccess {
        accessQueries++
        return access
    }

    override suspend fun save(request: SaveRequest): SaveResult {
        requests += request
        results.removeFirstOrNull()?.let { return it }
        return when (request.target) {
            SaveTarget.Album -> {
                SaveResult.Saved(SavedLocation(ALBUM, "content://media/album/${request.displayName}"))
            }

            SaveTarget.SameFolder -> {
                val folder = access.folder
                if (folder != null) {
                    SaveResult.Saved(SavedLocation(folder, "content://media/folder/${request.displayName}"))
                } else {
                    SaveResult.SavedElsewhere(
                        SavedLocation(ALBUM, "content://media/album/${request.displayName}"),
                        FallbackReason.FolderUnreachable,
                    )
                }
            }

            SaveTarget.Overwrite -> {
                val uri = request.source.uri ?: return SaveResult.Failed(ExportFailure.SourceGone)
                if (!consentGiven) SaveResult.NeedsConsent(ConsentRequest(uri)) else SaveResult.Saved(SavedLocation(null, uri))
            }
        }
    }

    companion object {
        const val ALBUM = "Pictures/Censorka"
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

    override suspend fun delete(path: String) {
        files -= path
    }

    override suspend fun clear(): Boolean {
        clears++
        files.clear()
        return true
    }
}
