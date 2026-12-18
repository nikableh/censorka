package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

/** A part of a picture decoded at 1 / [sample] of its size, placed by [rect] in the picture's own pixels. */
@Immutable
class PicturePatch(
    val rect: IntRect,
    val sample: Int,
    val bitmap: ImageBitmap,
)

/** Decodes a part of the file with a power of two sample. */
interface PatchDecoder : AutoCloseable {
    /** Null when the part no longer decodes, for example once closed. */
    suspend fun decode(
        rect: IntRect,
        sample: Int,
    ): PicturePatch?

    override fun close() {}
}

/**
 * An encoded file in the export preview. [base] is one decode sampled down to the screen, and [patches] decodes the
 * part in view sharper once the image is zoomed past what [base] holds, so a 50 megapixel file is never held at full
 * size. [patches] is null when the file cannot be read in parts, and then the base is all there is.
 */
@Immutable
class ViewerPicture(
    val size: IntSize,
    val base: ImageBitmap,
    val baseSample: Int,
    val patches: PatchDecoder?,
) : AutoCloseable {
    override fun close() {
        patches?.close()
    }
}

/**
 * Reads parts of a file through one [BitmapRegionDecoder]. A decode in flight keeps the decoder open, and the last one
 * to end after [close] frees it, so closing never waits for a decode.
 */
class FilePatches(
    private val decoder: BitmapRegionDecoder,
    private val dispatcher: CoroutineDispatcher,
) : PatchDecoder {
    private val lock = Any()
    private var running = 0
    private var closed = false

    override suspend fun decode(
        rect: IntRect,
        sample: Int,
    ): PicturePatch? =
        withContext(dispatcher) {
            synchronized(lock) {
                if (closed) return@withContext null
                running++
            }
            try {
                val options =
                    BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                decoder
                    .decodeRegion(Rect(rect.left, rect.top, rect.right, rect.bottom), options)
                    ?.let { PicturePatch(rect, sample, it.asImageBitmap()) }
            } catch (e: IllegalArgumentException) {
                null
            } catch (e: OutOfMemoryError) {
                null
            } finally {
                synchronized(lock) {
                    running--
                    if (closed && running == 0) decoder.recycle()
                }
            }
        }

    override fun close() {
        synchronized(lock) {
            closed = true
            if (running == 0) decoder.recycle()
        }
    }
}

/**
 * Opens [path] for the preview on a screen whose sides are [screen]. The base sample is the largest power of two that
 * keeps the picture at least as sharp as the screen along both its long and its short side, as Sift's viewer picks
 * it, so the base stays sharp whichever way the phone is held. Null when the file does not decode.
 */
suspend fun openViewerPicture(
    path: String,
    screen: IntSize,
    dispatcher: CoroutineDispatcher,
): ViewerPicture? =
    withContext(dispatcher) {
        val decoder =
            try {
                BitmapRegionDecoder.newInstance(path)
            } catch (e: IOException) {
                null
            } ?: return@withContext null
        val size = IntSize(decoder.width, decoder.height)
        val sample = screenSample(size, screen)
        val patches = FilePatches(decoder, dispatcher)
        val base = patches.decode(IntRect(0, 0, size.width, size.height), sample)
        if (base == null) {
            patches.close()
            return@withContext null
        }
        ViewerPicture(size, base.bitmap, sample, patches)
    }

/** The largest power of two that still leaves [size] at least as large as [screen] along both of its sides. */
fun screenSample(
    size: IntSize,
    screen: IntSize,
): Int {
    val long = max(size.width, size.height).toFloat()
    val short = min(size.width, size.height).toFloat()
    val ratio = max(long / max(screen.width, screen.height), short / max(1, min(screen.width, screen.height)))
    var sample = 1
    while (sample * 2 <= ratio) sample *= 2
    return sample
}
