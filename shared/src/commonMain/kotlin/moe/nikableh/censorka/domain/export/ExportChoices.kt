package moe.nikableh.censorka.domain.export

import moe.nikableh.censorka.domain.settings.DefaultFormat

/** The formats export writes. Same as original in Settings resolves to one of these through [resolve]. */
enum class ExportFormat(
    val mimeType: String,
    val extension: String,
) {
    Png("image/png", "png"),
    Jpeg("image/jpeg", "jpg"),

    /** Lossy WebP. */
    Webp("image/webp", "webp"),
    ;

    /** PNG is lossless, so Export hides the Quality row for it. */
    val hasQuality: Boolean get() = this != Png

    /** WebP has no place for a gain map. PNG got one so late that few apps read it, and Android writes it on new versions alone. */
    val holdsHdr: Boolean get() = this == Jpeg

    companion object {
        /** The format export can write for a source of [mimeType], or null for HEIC, AVIF and anything else. */
        fun of(mimeType: String?): ExportFormat? =
            when (mimeType?.lowercase()) {
                "image/png" -> Png
                "image/jpeg", "image/jpg", "image/pjpeg" -> Jpeg
                "image/webp" -> Webp
                else -> null
            }
    }
}

/** Same as original keeps PNG, JPEG and WebP and turns every other source format into JPEG. */
fun DefaultFormat.resolve(sourceMimeType: String?): ExportFormat =
    when (this) {
        DefaultFormat.SameAsOriginal -> ExportFormat.of(sourceMimeType) ?: ExportFormat.Jpeg
        DefaultFormat.Png -> ExportFormat.Png
        DefaultFormat.Jpeg -> ExportFormat.Jpeg
        DefaultFormat.Webp -> ExportFormat.Webp
    }

/** Frame 13's quality slider. */
object ExportQuality {
    const val MIN: Int = 0
    const val MAX: Int = 100
    const val DEFAULT: Int = 90

    fun coerce(quality: Int): Int = quality.coerceIn(MIN, MAX)
}

/**
 * What Export changed for the open image only. Null follows Settings, or [ExportQuality.DEFAULT] for quality. Kept in
 * the draft so it survives process death, and never written back to Settings. [keepMetadata] and [keepHdr] have no setting
 * to follow, so every image starts without either.
 */
data class ExportChoices(
    val format: ExportFormat? = null,
    val quality: Int? = null,
    val keepMetadata: Boolean = false,
    val keepHdr: Boolean = false,
)

/** How an export writes a document into a file. [quality] is ignored for a [format] that has none. */
data class EncodeOptions(
    val format: ExportFormat,
    val quality: Int = ExportQuality.DEFAULT,
    val keepMetadata: Boolean = false,
    val keepHdr: Boolean = false,
)

/** The format Save copy writes, with [defaultFormat] from Settings when Export left it open. */
fun ExportChoices.resolveFormat(
    defaultFormat: DefaultFormat,
    sourceMimeType: String?,
): ExportFormat = format ?: defaultFormat.resolve(sourceMimeType)

/** The quality Save copy writes in [format], or null for PNG, which has none. */
fun ExportChoices.qualityFor(format: ExportFormat): Int? = if (format.hasQuality) quality ?: ExportQuality.DEFAULT else null

/** Whether Save copy keeps HDR in [format]. The choice stays while another format is picked. */
fun ExportChoices.keepsHdr(format: ExportFormat): Boolean = keepHdr && format.holdsHdr
