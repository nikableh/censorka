package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Gainmap
import android.graphics.Paint
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.render.LayerSources
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.plainGain
import kotlin.math.roundToInt

/** Removes an HDR gain map, which `Bitmap.compress` would otherwise write back out. */
fun Bitmap.clearGainmap() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && hasGainmap()) gainmap = null
}

/**
 * Takes the gain map off this bitmap, or gives null when it has none that an export can keep. One that darkens an HDR
 * picture for other screens is dropped, since export writes the picture without HDR and brightens it.
 */
fun Bitmap.takeGainmap(): Gainmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
    val taken = gainmap ?: return null
    gainmap = null
    val darkens = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && taken.gainmapDirection == Gainmap.GAINMAP_DIRECTION_HDR_TO_SDR
    return if (darkens) null else taken
}

/**
 * Gives this gain map the corners, the visible layers and the transform of [document], as export gives them to the photo.
 * A layer of any style leaves the value that adds no light, so nothing of the picture is left under it.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
suspend fun Gainmap.edit(
    document: Document,
    renderer: RedactionRenderer,
    sources: LayerSources,
) {
    val page = values().let { all -> document.corners?.let { all.flattened(document.photoSize, it) } ?: all }
    fillUnder(renderer.gainMapCells(document, page.width, page.height, sources), page)
    // Straighten leaves cells at the edge half clear, which no gain map can be
    gainmapContents = page.toOutputFrame(document.imageSize, document.transform).apply { setHasAlpha(false) }
}

/**
 * What this gain map holds as an opaque sRGB bitmap that can be drawn and changed. Its values are no colours, so they are
 * never converted, whatever colour space the file gives them.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun Gainmap.values(): Bitmap {
    val contents = gainmapContents
    if (contents.config == Bitmap.Config.ALPHA_8) {
        // One value a pixel comes as alpha, which white paint over black turns into grey of the same value
        return createBitmap(contents.width, contents.height).also {
            Canvas(it).apply {
                drawColor(Color.BLACK)
                drawBitmap(contents, 0f, 0f, Paint().apply { color = Color.WHITE })
            }
        }
    }
    return contents.copy(Bitmap.Config.ARGB_8888, true).apply {
        setColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        setHasAlpha(false)
    }
}

/** Puts the value that adds no light into the [covered] cells of [values]. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun Gainmap.fillUnder(
    covered: BooleanArray,
    values: Bitmap,
) {
    val (red, green, blue) = List(3) { (plainGain(ratioMin[it], ratioMax[it], gamma[it]) * 255f).roundToInt() }
    val plain = Color.rgb(red, green, blue)
    val row = IntArray(values.width)
    for (y in 0 until values.height) {
        values.getPixels(row, 0, row.size, 0, y, row.size, 1)
        for (x in row.indices) if (covered[y * row.size + x]) row[x] = plain
        values.setPixels(row, 0, row.size, 0, y, row.size, 1)
    }
}
