package moe.nikableh.censorka.domain.render

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.platform.AppDispatchers
import okio.IOException
import kotlin.concurrent.Volatile
import kotlin.math.ceil
import kotlin.math.floor

/**
 * What a smart fill takes its colour from: the photo under [shape], with the [pictures], layers with their own pixels,
 * that lie below the fill there, bottom first. Redactions below it do not count.
 */
data class FillSample(
    val shape: LayerShape,
    val pictures: List<LayerShape.Framed> = emptyList(),
)

/** What layers draw that comes from the files and not from the pixels under them. */
fun interface LayerSources {
    /**
     * The colour smart fill paints for [sample], as 0xAARRGGBB. Null only when the shape covers no source pixel. A file that
     * cannot be read throws [okio.IOException], so a failed read never leaves a layer undrawn.
     */
    suspend fun colourOf(sample: FillSample): Int?

    val pictures: LayerPictures get() = LayerPictures()
}

/**
 * Full resolution sampling of one open image. Smart fill takes its median from here, so the preview and the export
 * paint the same colour whatever size the preview is. Medians are kept per sample, so undo, redo and redraws do not
 * read the source again. Close it when the image closes.
 */
class SourceSampler(
    val reader: SourceRegionReader,
    private val rasterizer: MaskRasterizer,
    private val dispatchers: AppDispatchers,
    override val pictures: LayerPictures = LayerPictures(),
) : LayerSources,
    AutoCloseable {
    private val mutex = Mutex()
    private val medians = LinkedHashMap<FillSample, Median>()

    val imageSize get() = reader.imageSize

    /** The median of the pixels under the sample's shape, read tile by tile so a large layer never needs a large buffer. */
    override suspend fun colourOf(sample: FillSample): Int? {
        mutex.withLock { medians[sample]?.let { return it.colour } }
        val colour = withContext(dispatchers.compute) { median(sample) }
        mutex.withLock {
            medians.remove(sample)
            medians[sample] = Median(colour)
            if (medians.size > MAX_CACHED) medians.remove(medians.keys.first())
        }
        return colour
    }

    override fun close() = reader.close()

    private suspend fun median(sample: FillSample): Int? {
        val area =
            sample.shape
                .bounds()
                ?.inflate(EDGE)
                ?.covering()
                ?.intersect(PixelRect.of(imageSize)) ?: return null
        if (area.isEmpty) return null
        val accumulator = MedianAccumulator()
        for (top in area.top until area.bottom step TILE) {
            for (left in area.left until area.right step TILE) {
                currentCoroutineContext().ensureActive()
                val tile = PixelRect(left, top, minOf(TILE, area.right - left), minOf(TILE, area.bottom - top))
                val pixels = reader.read(tile)
                val scale = tile.size.scaleTo(pixels.width, pixels.height)
                val mask = rasterizer.maskAt(sample.shape, left.toFloat(), top.toFloat(), scale, pixels.width, pixels.height) ?: continue
                for (picture in sample.pictures) {
                    val covered = rasterizer.maskAt(picture, left.toFloat(), top.toFloat(), scale, pixels.width, pixels.height) ?: continue
                    pixels.drawPicture(pictures, picture, covered, left.toFloat(), top.toFloat(), scale, opacity = 1f, live = false)
                }
                accumulator.add(pixels, mask)
            }
        }
        return accumulator.median()
    }

    private class Median(
        val colour: Int?,
    )

    private companion object {
        /** The rasterizer may round an edge into the pixel past the geometric bounds. */
        const val EDGE = 1f

        /** 4 MB of ARGB per read. */
        const val TILE = 1024

        /** Far more shapes than one image's history holds smart fill layers. */
        const val MAX_CACHED = 256
    }
}

/** [shape]'s mask over [width] by [height] pixels that start at ([originX], [originY]) of the image. */
internal fun MaskRasterizer.maskAt(
    shape: LayerShape,
    originX: Float,
    originY: Float,
    scale: Float,
    width: Int,
    height: Int,
): Mask? {
    val placed = if (originX == 0f && originY == 0f) shape else shape.translated(Point(-originX, -originY))
    return rasterize(placed, scale, width, height)
}

/** Opens a [SourceSampler] per image. */
@Inject
class SourceSamplers(
    private val readers: SourceRegionReaders,
    private val rasterizer: MaskRasterizer,
    private val texts: TextPainter,
    private val dispatchers: AppDispatchers,
) {
    /**
     * [photoSize] and [corners] are the document's, and the sampler reads the image they make. Null when the file does not
     * decode at that size.
     */
    private suspend fun open(
        path: String,
        photoSize: ImageSize,
        corners: PageCorners?,
        pictures: LayerPictures,
    ): SourceSampler? {
        val photo = readers.open(path, photoSize) ?: return null
        if (photo.imageSize != photoSize) {
            photo.close()
            return null
        }
        val reader = if (corners == null) photo else FlattenedRegionReader(photo, corners)
        return SourceSampler(reader, rasterizer, dispatchers, pictures)
    }

    /** A sampler that opens on its first use. The images added to the document open apart from it, each on its own. */
    fun openLazily(
        files: DraftFiles,
        photoSize: ImageSize,
        corners: PageCorners?,
    ): LazySourceSampler {
        val images = FileImages(readers, files, dispatchers)
        val pictures = LayerPictures(images, texts)
        return LazySourceSampler(images, pictures) { open(files.sourcePath, photoSize, corners, pictures) }
    }
}

/** The whole pixels a shape's bounds touch. */
internal fun Rect.covering(): PixelRect {
    val l = floor(left).toInt()
    val t = floor(top).toInt()
    return PixelRect(l, t, ceil(right).toInt() - l, ceil(bottom).toInt() - t)
}

/**
 * A [SourceSampler] opened on first use, so a render with no smart fill layer never reads the source at full
 * resolution. A failed open throws [IOException] on that use and every later one, so a smart fill layer is never
 * left undrawn. Close it when the image closes, even during an open.
 */
class LazySourceSampler(
    private val images: FileImages,
    override val pictures: LayerPictures,
    private val open: suspend () -> SourceSampler?,
) : LayerSources,
    AutoCloseable {
    private val mutex = Mutex()
    private var failed = false

    @Volatile private var opened: SourceSampler? = null

    @Volatile private var closed = false

    /** The open sampler. Throws [IOException] when the source does not open at the document's size. */
    suspend fun get(): SourceSampler =
        mutex.withLock {
            opened?.let { return it }
            if (closed) throw CancellationException("Sampler closed")
            if (failed) throw IOException("Source did not open at full resolution")
            // Kept even when the caller is cancelled, so a render the next edit cancels does not waste a full decode
            withContext(NonCancellable) {
                val sampler = open()
                if (sampler == null) failed = true else opened = sampler
            }
            // close() takes no lock, so either it sees the sampler or this sees the flag. A second close does nothing
            if (closed) {
                opened?.close()
                throw CancellationException("Sampler closed")
            }
            opened ?: throw IOException("Source did not open at full resolution")
        }

    override suspend fun colourOf(sample: FillSample): Int? = get().colourOf(sample)

    override fun close() {
        closed = true
        opened?.close()
        images.close()
    }
}
