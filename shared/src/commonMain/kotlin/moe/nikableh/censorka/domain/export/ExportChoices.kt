package moe.nikableh.censorka.domain.export

import moe.nikableh.censorka.domain.geometry.ImageSize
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

    /** The most pixels a side can have in a file. PNG's own limit is far past what an image here can have. */
    val longestSide: Int
        get() =
            when (this) {
                Png -> Int.MAX_VALUE
                Jpeg -> 65_500
                Webp -> 16_383
            }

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
 * the draft so it survives process death, and never written back to Settings. [keepMetadata], [resize] and
 * [maxKilobytes] have no setting to follow, so every image starts without them.
 */
data class ExportChoices(
    val format: ExportFormat? = null,
    val quality: Int? = null,
    val keepMetadata: Boolean = false,
    /** Null keeps the image's own size. */
    val resize: Resize? = null,
    /** The largest file Limit file size allows, or null with it off. */
    val maxKilobytes: Int? = null,
)

/**
 * How an export writes a document into a file. [quality] is ignored for a [format] that has none. [size] is the size in
 * pixels, or null for the image's own. A file longer than [maxBytes] is made again from a smaller image until it fits.
 */
data class EncodeOptions(
    val format: ExportFormat,
    val quality: Int = ExportQuality.DEFAULT,
    val keepMetadata: Boolean = false,
    val size: ImageSize? = null,
    val maxBytes: Long? = null,
)

/** The format Save copy writes, with [defaultFormat] from Settings when Export left it open. */
fun ExportChoices.resolveFormat(
    defaultFormat: DefaultFormat,
    sourceMimeType: String?,
): ExportFormat = format ?: defaultFormat.resolve(sourceMimeType)

/** The quality Save copy writes in [format], or null for PNG, which has none. */
fun ExportChoices.qualityFor(format: ExportFormat): Int? = if (format.hasQuality) quality ?: ExportQuality.DEFAULT else null

/** What Save copy writes in [format] for an image of [imageSize]. */
fun ExportChoices.encodeOptions(
    format: ExportFormat,
    imageSize: ImageSize,
): EncodeOptions =
    EncodeOptions(
        format = format,
        quality = qualityFor(format) ?: ExportQuality.DEFAULT,
        keepMetadata = keepMetadata,
        size = resize.sizeFor(imageSize, format).takeIf { it != imageSize },
        maxBytes = maxKilobytes?.let(FileLimit::bytes),
    )
