package moe.nikableh.censorka.data.export

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.settings.SaveTarget

/** Where Album saves, as MediaStore's relative path. Data, not text, so every language shows the same folder. */
const val ALBUM_FOLDER: String = "Pictures/Censorka"

/** Why an export step did not finish. The app says it after "Couldn't save." and the like, frame 30. */
enum class ExportFailure {
    /** The source at full resolution, or the turned copy of it, did not fit in memory. */
    NotEnoughMemory,

    /** The draft's copy of the source no longer decodes. */
    SourceUnreadable,

    /** The device storage is full, frame 30. */
    StorageFull,

    /** The platform refused the write, for example a grant that is gone. */
    NoWriteAccess,

    /** The file Overwrite should replace no longer exists. */
    SourceGone,

    /** Overwrite failed partway through, after the original was emptied, so the original may be incomplete. */
    OriginalIncomplete,

    /** Any other failed write or encode. */
    WriteFailed,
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
 * The platform export job. It decodes the source at [sourcePath] at full resolution in sRGB with the orientation
 * applied, drops any HDR gain map, draws the document's visible layers fully opaque through
 * [moe.nikableh.censorka.domain.render.RedactionRenderer] in export mode, and applies the image transform. Never throws
 * at the caller except [kotlinx.coroutines.CancellationException].
 */
fun interface ExportFlattener {
    suspend fun flatten(
        document: Document,
        sourcePath: String,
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
 * holds pixels, an sRGB profile at most, and nothing else. [quality] is from 0 to 100 and ignored for PNG. Never throws
 * at the caller except [kotlinx.coroutines.CancellationException].
 */
fun interface PhotoEncoder {
    suspend fun encode(
        image: FlattenedImage,
        format: ExportFormat,
        quality: Int,
        outputPath: String,
    ): EncodeResult
}

/** What the source allows right now. A grant can be gone after a restore, so this is asked again, not stored. */
data class SourceAccess(
    /** The source's folder, such as "DCIM/Camera", when the platform can read it. Same folder saves there. */
    val folder: String?,
    /** Overwrite can write through the source URI, maybe after the system consent dialog. */
    val canOverwrite: Boolean,
)

/** One save of an encoded file. A retry after consent passes the same request again. */
data class SaveRequest(
    /** The encoded file in the export cache. The saver copies it and leaves it in place. */
    val encodedPath: String,
    val target: SaveTarget,
    val format: ExportFormat,
    /** The neutral name, such as "image-7f3a.jpg". Overwrite keeps the source's own name and ignores it. */
    val displayName: String,
    val source: SourceInfo,
)

/** Where a saved file went. */
data class SavedLocation(
    /** The folder to name in the message, such as "Pictures/Censorka". Null for Overwrite, which names the file. */
    val folder: String?,
    /** What Open on the message views. */
    val uri: String,
)

/** The system consent dialog the app launches before Overwrite can write a file Censorka did not create. */
data class ConsentRequest(
    val uri: String,
)

enum class FallbackReason {
    /** Same folder could not read or write the source's folder, frame 27. */
    FolderUnreachable,
}

sealed interface SaveResult {
    data class Saved(
        val where: SavedLocation,
    ) : SaveResult

    /** Overwrite needs the user's consent first. Nothing was written. */
    data class NeedsConsent(
        val consent: ConsentRequest,
    ) : SaveResult

    /** Saved, but not where asked, frame 27. */
    data class SavedElsewhere(
        val where: SavedLocation,
        val why: FallbackReason,
    ) : SaveResult

    data class Failed(
        val reason: ExportFailure,
    ) : SaveResult
}

/**
 * Writes an encoded file to shared storage: the album, the source's folder, or over the source. Never throws at the
 * caller except [kotlinx.coroutines.CancellationException]. Share and Copy never come here.
 */
interface PhotoSaver {
    suspend fun access(source: SourceInfo): SourceAccess

    suspend fun save(request: SaveRequest): SaveResult
}
