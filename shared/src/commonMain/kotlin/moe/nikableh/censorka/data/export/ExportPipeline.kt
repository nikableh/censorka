package moe.nikableh.censorka.data.export

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize

/** Where Save copy writes, as MediaStore's relative path. Data, not text, so every language shows the same folder. */
const val ALBUM_FOLDER: String = "Pictures/Censorka"

/** Why an export step did not finish. The app says it after "Couldn't save." and the like, frame 30. */
enum class ExportFailure {
    /** The source at full resolution, or the turned copy of it, did not fit in memory. */
    NotEnoughMemory,

    /** The draft's copy of the source no longer decodes. */
    SourceUnreadable,

    /** The device storage is full, frame 30. */
    StorageFull,

    /** The platform refused the write. */
    NoWriteAccess,

    /** Any other failed write or encode. */
    WriteFailed,

    /** No image is small enough for the file size limit, since the metadata kept in the file is larger than that. */
    OverFileLimit,
}

/**
 * The redacted image at full resolution, held by the platform, such as a bitmap. Shared code never sees its pixels,
 * so `commonMain` stays free of platform image types. Close it once it has been encoded.
 */
interface FlattenedImage : AutoCloseable {
    val width: Int
    val height: Int
}

sealed interface FlattenResult {
    data class Flattened(
        val image: FlattenedImage,
    ) : FlattenResult

    data class Failed(
        val reason: ExportFailure,
    ) : FlattenResult
}

/**
 * The platform export job. It decodes the source in [files] at full resolution in sRGB with the orientation
 * applied, draws the document's visible layers fully opaque through
 * [moe.nikableh.censorka.domain.render.RedactionRenderer] in export mode, and applies the image transform. An HDR gain map
 * is dropped, or with [flatten]'s `keepHdr` kept with nothing left in it under a visible layer. Never throws at the caller except [kotlinx.coroutines.CancellationException].
 */
fun interface ExportFlattener {
    suspend fun flatten(
        document: Document,
        files: DraftFiles,
        keepHdr: Boolean,
    ): FlattenResult
}

/**
 * Draws [FlattenedImage] at another size, smoothed both ways, as a new image. A gain map it kept goes along. Never throws at
 * the caller except [kotlinx.coroutines.CancellationException].
 */
fun interface ImageResizer {
    suspend fun resize(
        image: FlattenedImage,
        size: ImageSize,
    ): FlattenResult
}

sealed interface EncodeResult {
    data object Encoded : EncodeResult

    data class Failed(
        val reason: ExportFailure,
    ) : EncodeResult
}

/**
 * Encodes pixels into a fresh file and renders nothing itself. No metadata block is copied from anywhere, so the file
 * holds pixels, an sRGB profile at most, and nothing else. A JPEG of an image that kept its gain map holds that too, with
 * what describes it. [ExportMetadata] adds what the user keeps afterwards. [quality] is from 0 to 100 and ignored for PNG.
 * Never throws at the caller except [kotlinx.coroutines.CancellationException].
 */
fun interface PhotoEncoder {
    suspend fun encode(
        image: FlattenedImage,
        format: ExportFormat,
        quality: Int,
        outputPath: String,
    ): EncodeResult
}

/** One save of an encoded file. */
data class SaveRequest(
    /** The encoded file in the export cache. The saver copies it and leaves it in place. */
    val encodedPath: String,
    val format: ExportFormat,
    /** The neutral name, such as "image-7f3a.jpg". */
    val displayName: String,
)

sealed interface SaveResult {
    data class Saved(
        /** What Open on the message views. */
        val uri: String,
    ) : SaveResult

    data class Failed(
        val reason: ExportFailure,
    ) : SaveResult
}

/**
 * Writes an encoded file to [ALBUM_FOLDER] in shared storage, always as a new file. Never throws at the caller except
 * [kotlinx.coroutines.CancellationException]. Share and Copy never come here.
 */
fun interface PhotoSaver {
    suspend fun save(request: SaveRequest): SaveResult
}
