package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.platform.AppDispatchers
import okio.IOException
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** [pixels] of an image from ([left], [top]) of it on, each [spanX] by [spanY] of its own pixels large. */
class ImagePart(
    val pixels: Pixels,
    val left: Int,
    val top: Int,
    val spanX: Double,
    val spanY: Double,
)

/** Reads the images added as layers. */
interface AddedImages {
    /**
     * At least [area] of [image], in its own pixels, halved [halvings] times. A [live] read may come halved more often, so
     * that no frame waits for the file. Throws [okio.IOException] when the file cannot be read, so that a layer is never
     * left out unnoticed.
     */
    suspend fun read(
        image: LayerShape.Image,
        area: PixelRect,
        halvings: Int,
        live: Boolean,
    ): ImagePart

    /** Of a document that has none. */
    object None : AddedImages {
        override suspend fun read(
            image: LayerShape.Image,
            area: PixelRect,
            halvings: Int,
            live: Boolean,
        ): ImagePart = throw IOException("No file for ${image.id}")
    }
}

/**
 * Reads added images from the [files] of their draft. Each keeps the largest copy of up to [KEPT_EACH] pixels in memory with its halves,
 * and more detail than that is read from the file. Close it when the document closes, even during a read.
 */
class FileImages(
    private val readers: SourceRegionReaders,
    private val files: DraftFiles,
    private val dispatchers: AppDispatchers,
) : AddedImages,
    AutoCloseable {
    private val mutex = Mutex()

    @Volatile private var open = emptyMap<ImageId, OpenImage>()

    @Volatile private var closed = false
    private var uses = 0L

    override suspend fun read(
        image: LayerShape.Image,
        area: PixelRect,
        halvings: Int,
        live: Boolean,
    ): ImagePart {
        val opened = mutex.withLock { open[image.id] ?: withContext(NonCancellable) { open(image) } }
        if (!live && halvings < opened.halvings) {
            val pixels = opened.reader.read(area, 1 shl halvings)
            return ImagePart(pixels, area.left, area.top, area.width.toDouble() / pixels.width, area.height.toDouble() / pixels.height)
        }
        return mutex.withLock { withContext(NonCancellable + dispatchers.compute) { kept(opened, halvings) } }
    }

    private suspend fun open(image: LayerShape.Image): OpenImage {
        if (closed) throw CancellationException("Images closed")
        val reader = readers.open(files.imagePath(image.id), image.size) ?: throw IOException("${image.id} did not open")
        if (reader.imageSize != image.size) {
            reader.close()
            throw IOException("${image.id} is not ${image.size}")
        }
        val opened = OpenImage(reader)
        open = open + (image.id to opened)
        // close() takes no lock, so either it sees the reader or this sees the flag
        if (closed) {
            reader.close()
            throw CancellationException("Images closed")
        }
        return opened
    }

    private suspend fun kept(
        image: OpenImage,
        halvings: Int,
    ): ImagePart {
        val size = image.reader.imageSize
        image.lastUse = ++uses
        if (image.levels.isEmpty()) {
            image.levels += image.reader.read(PixelRect.of(size), 1 shl image.halvings)
            while (open.values.count { it.levels.isNotEmpty() } > MAX_KEPT) {
                open.values
                    .filter { it.levels.isNotEmpty() }
                    .minBy { it.lastUse }
                    .levels
                    .clear()
            }
        }
        val wanted = max(0, halvings - image.halvings)
        while (image.levels.size <= wanted && image.levels.last().let { it.width > 1 || it.height > 1 }) {
            image.levels += image.levels.last().halved()
        }
        val level = minOf(wanted, image.levels.lastIndex)
        val first = image.levels.first()
        val times = (1 shl level).toDouble()
        return ImagePart(
            image.levels[level],
            0,
            0,
            size.width.toDouble() / first.width * times,
            size.height.toDouble() / first.height * times,
        )
    }

    override fun close() {
        closed = true
        open.values.forEach { it.reader.close() }
    }

    private class OpenImage(
        val reader: SourceRegionReader,
    ) {
        /** How often the first of [levels] is halved. */
        val halvings: Int = halvingsWithin(reader.imageSize)
        val levels = mutableListOf<Pixels>()
        var lastUse = 0L
    }

    private companion object {
        /** 16 MB of ARGB, a phone's screenshot at full size. */
        const val KEPT_EACH = 4L * 1024 * 1024

        /** Images whose pixels stay in memory at once. Others are read again when they draw. */
        const val MAX_KEPT = 3

        fun halvingsWithin(size: ImageSize): Int {
            var halvings = 0
            while ((size.width.toLong() * size.height) shr (2 * halvings) > KEPT_EACH) halvings++
            return halvings
        }
    }
}

/** Half the size each way, every pixel the average of the four it covers, each counted by its alpha. */
internal fun Pixels.halved(): Pixels {
    val half = Pixels((width + 1) / 2, (height + 1) / 2)
    val mean = Mean()
    for (y in 0 until half.height) {
        for (x in 0 until half.width) {
            val right = minOf(x * 2 + 1, width - 1)
            val lower = minOf(y * 2 + 1, height - 1)
            val a = this[x * 2, y * 2]
            val b = this[right, y * 2]
            val c = this[x * 2, lower]
            val d = this[right, lower]
            half.argb[y * half.width + x] =
                if (a == b && a == c && a == d) {
                    a
                } else {
                    mean.clear()
                    mean.add(a)
                    mean.add(b)
                    mean.add(c)
                    mean.add(d)
                    mean.colour()
                }
        }
    }
    return half
}

/** The average of some colours, each counted by its alpha. */
private class Mean {
    private var count = 0
    private var alpha = 0L
    private var red = 0L
    private var green = 0L
    private var blue = 0L

    fun clear() {
        count = 0
        alpha = 0
        red = 0
        green = 0
        blue = 0
    }

    fun add(argb: Int) {
        val weight = argb ushr 24
        count++
        alpha += weight
        red += weight * (argb shr 16 and 0xFF)
        green += weight * (argb shr 8 and 0xFF)
        blue += weight * (argb and 0xFF)
    }

    fun colour(): Int {
        if (alpha == 0L) return 0

        fun level(sum: Long): Int = ((sum + alpha / 2) / alpha).toInt()
        return ((alpha + count / 2) / count).toInt() shl 24 or (level(red) shl 16) or (level(green) shl 8) or level(blue)
    }
}

/**
 * The colours of [image] at every pixel of [rect], in a buffer that starts at ([originX], [originY]) of the photo with
 * [scale] pixels to one of it. Past the image's edge its nearest pixel goes on. At its own size on whole pixels these are
 * exactly the file's own pixels.
 */
internal suspend fun AddedImages.sampled(
    image: LayerShape.Image,
    rect: PixelRect,
    originX: Float,
    originY: Float,
    scale: Float,
    live: Boolean,
): Pixels {
    val place = Placement(image, originX, originY, scale)
    var halvings = 0
    // A half is one both ways, so an image squeezed one way is read for the other and averaged along the first
    while (min(place.across, abs(place.down)) >= 2 shl halvings) halvings++
    val whole = PixelRect.of(image.size)
    val reached =
        Rect
            .of(rect.cornerPoints().map { (x, y) -> Point(place.u(x, y).toFloat(), place.v(x, y).toFloat()) })
            .inflate((2 shl halvings) + 1f)
    val left = reached.left.toInt().coerceIn(0, whole.width - 1)
    val top = reached.top.toInt().coerceIn(0, whole.height - 1)
    val right = (reached.right.toInt() + 1).coerceIn(left + 1, whole.width)
    val bottom = (reached.bottom.toInt() + 1).coerceIn(top + 1, whole.height)
    val part = read(image, PixelRect(left, top, right - left, bottom - top), halvings, live)
    val pixels = part.pixels

    fun x(u: Double) = (u - part.left) / part.spanX - 0.5

    fun y(v: Double) = (v - part.top) / part.spanY - 0.5
    val out = Pixels(rect.width, rect.height)
    val exact = part.spanX == 1.0 && part.spanY == 1.0 && place.isOnPixels(rect)
    // One sample a pixel would skip some of the image where a pixel spans more of it. A live one may, up to a halving
    val from = if (live) 2.0 else SPREAD_FROM

    fun samples(
        shrink: Double,
        span: Double,
    ): Int = if (shrink > span * from) ceil(shrink / span).toInt() else 1
    val across = samples(place.across, part.spanX)
    val down = samples(abs(place.down), part.spanY)
    val mean = Mean()
    for (row in 0 until rect.height) {
        val py = rect.top + row + 0.5
        for (column in 0 until rect.width) {
            val px = rect.left + column + 0.5
            out.argb[row * rect.width + column] =
                if (exact) {
                    pixels[
                        x(place.u(px, py)).roundToInt().coerceIn(0, pixels.width - 1),
                        y(place.v(px, py)).roundToInt().coerceIn(0, pixels.height - 1),
                    ]
                } else if (across == 1 && down == 1) {
                    pixels.between(x(place.u(px, py)), y(place.v(px, py)))
                } else {
                    mean.clear()
                    val u = place.u(px, py)
                    val v = place.v(px, py)
                    for (j in 0 until down) {
                        val sampleY = y(v + ((j + 0.5) / down - 0.5) * place.down)
                        for (i in 0 until across) mean.add(pixels.between(x(u + ((i + 0.5) / across - 0.5) * place.across), sampleY))
                    }
                    mean.colour()
                }
        }
    }
    return out
}

/** [over] drawn on [under] at [amount], from 0 to 1, each with its own alpha. */
internal fun drawOver(
    under: Int,
    over: Int,
    amount: Float,
): Int {
    val top = (over ushr 24) / 255f * amount
    if (top <= 0f) return under
    if (top >= 1f) return over
    val bottom = (under ushr 24) / 255f * (1f - top)
    val alpha = top + bottom
    var colour = (alpha * 255f).roundToInt() shl 24
    for (shift in 0..16 step 8) {
        val level = ((over shr shift and 0xFF) * top + (under shr shift and 0xFF) * bottom) / alpha
        colour = colour or (level.roundToInt().coerceIn(0, 0xFF) shl shift)
    }
    return colour
}

/** Takes a pixel of a render to the pixel of the added image it shows. */
private class Placement(
    image: LayerShape.Image,
    originX: Float,
    originY: Float,
    scale: Float,
) {
    /** How many of the image's pixels one of the render spans across the image. */
    val across: Double = image.size.width / (image.frame.width.toDouble() * scale)

    /** How many it spans down the image, negative when the image's rows run up. */
    val down: Double = image.size.height / (image.frame.height.toDouble() * scale) * if (image.flipped) -1 else 1
    private val right = Point(1f, 0f).turned(-image.frame.rotationDegrees)
    private val below = Point(0f, 1f).turned(-image.frame.rotationDegrees)
    private val centreX =
        (
            image.frame.center.x
                .toDouble() - originX
        ) * scale
    private val centreY =
        (
            image.frame.center.y
                .toDouble() - originY
        ) * scale
    private val middleX = image.size.width / 2.0
    private val middleY = image.size.height / 2.0

    fun u(
        x: Double,
        y: Double,
    ): Double = middleX + ((x - centreX) * right.x + (y - centreY) * below.x) * across

    fun v(
        x: Double,
        y: Double,
    ): Double = middleY + ((x - centreX) * right.y + (y - centreY) * below.y) * down

    /** Whether each pixel of [rect] shows one whole pixel of the image. */
    fun isOnPixels(rect: PixelRect): Boolean {
        if (abs(right.x * right.y) > TILT || abs(across - 1) > TILT || abs(abs(down) - 1) > TILT) return false
        return rect.cornerPoints().all { (x, y) -> isWhole(u(x, y)) && isWhole(v(x, y)) }
    }

    private fun isWhole(value: Double) = abs(value - kotlin.math.round(value)) < NEAR_WHOLE
}

private fun PixelRect.cornerPoints(): List<Pair<Double, Double>> =
    listOf(left to top, right to top, right to bottom, left to bottom).map { (x, y) -> x.toDouble() to y.toDouble() }

private const val SPREAD_FROM = 1.2
private const val TILT = 1e-3

/** Floats put a frame that was scaled and scaled back this near to where it was. */
private const val NEAR_WHOLE = 0.02
