package moe.nikableh.censorka.render

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.document.BuiltInFont
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.TextBackground
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.document.TextOutline
import moe.nikableh.censorka.domain.document.TextShadow
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class AndroidTextPainterTest {
    private val fonts =
        AndroidFonts(ApplicationProvider.getApplicationContext<Context>().resources, BuiltInFont::resources, addedFile = { "none" })
    private val painter = AndroidTextPainter(fonts, AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined))

    private val dressed =
        TextLook(
            rgb = 0xFF0000,
            outline = TextOutline(on = true),
            shadow = TextShadow(blur = 40, on = true),
            opacity = 60,
        )

    /** [words] in the middle of a photo of 400 by 300. */
    private fun text(
        words: String,
        look: TextLook,
        size: Float = 40f,
        degrees: Float = 0f,
    ): LayerShape.Text {
        val box = runBlocking { painter.measure(words, look) }
        return LayerShape.Text(words, look, size, RegionPrimitive.Rectangle(MIDDLE, box.width * size, box.height * size, degrees))
    }

    private fun draw(
        text: LayerShape.Text,
        rect: PixelRect,
        scale: Float = 1f,
        originX: Float = 0f,
        originY: Float = 0f,
    ): Pixels = runBlocking { painter.draw(text, rect, originX, originY, scale) }

    private fun Pixels.inked(): PixelRect {
        val on = argb.indices.filter { argb[it] ushr 24 > 0x40 }
        val left = on.minOf { it % width }
        val top = on.minOf { it / width }
        return PixelRect(left, top, on.maxOf { it % width } + 1 - left, on.maxOf { it / width } + 1 - top)
    }

    @Test
    fun theLettersFillTheirBox() {
        for (font in BuiltInFont.entries) {
            val text = text("HOH", TextLook(font = TextFont.BuiltIn(font)))
            val ink = draw(text, WHOLE).inked()
            val box = text.frame
            assertEquals("$font across", box.width, ink.width.toFloat(), 14f)
            assertEquals("$font middle", MIDDLE.x, ink.left + ink.width / 2f, 4f)
            assertTrue("$font $ink", ink.top >= MIDDLE.y - box.height / 2 && ink.bottom <= MIDDLE.y + box.height / 2)
        }
    }

    @Test
    fun aStretchedTextFillsItsBoxAndStaysInItsReach() {
        val plain = text("HOH", TextLook(), size = 30f)
        val before = draw(plain, WHOLE).inked()
        for ((across, down) in listOf(2.5f to 1f, 1f to 2f, 0.5f to 1f)) {
            val shape = plain.framedBy(plain.frame.copy(width = plain.frame.width * across, height = plain.frame.height * down))
            val ink = draw(shape as LayerShape.Text, WHOLE).inked()
            assertEquals(before.width * across, ink.width.toFloat(), 3f)
            assertEquals(before.height * down, ink.height.toFloat(), 3f)
        }
        val shaded = text("HOH", TextLook(shadow = TextShadow(blur = 100, distance = 0, on = true)), size = 30f)
        for (across in listOf(4f, 0.3f)) {
            val shape = shaded.framedBy(shaded.frame.copy(width = shaded.frame.width * across)) as LayerShape.Text
            val reach = shape.reach.bounds()!!.inflate(1f)
            val pixels = draw(shape, WHOLE)
            for (y in 0 until WHOLE.height) {
                for (x in 0 until WHOLE.width) {
                    if (pixels[x, y] ushr 24 > 3) assertTrue("$across at $x, $y", Point(x + 0.5f, y + 0.5f) in reach)
                }
            }
        }
    }

    @Test
    fun aTextInPartsIsTheTextInOne() {
        val text = text("Aßg\nfй", dressed, degrees = 20f)
        val whole = draw(text, WHOLE)
        val left = draw(text, PixelRect(0, 0, 190, HEIGHT))
        val right = draw(text, PixelRect(0, 0, WIDTH - 190, HEIGHT), originX = 190f)
        val joined = Pixels(WIDTH, HEIGHT)
        joined.write(PixelRect(0, 0, 190, HEIGHT), left)
        joined.write(PixelRect(190, 0, WIDTH - 190, HEIGHT), right)
        val worst = whole.argb.indices.maxOf { difference(whole.argb[it], joined.argb[it]) }
        assertTrue("A seam of $worst levels", worst <= 3)
    }

    @Test
    fun aLargerRenderIsTheSamePicture() {
        val text = text("Ovo\nHe", dressed)
        val one = draw(text, WHOLE)
        val twice = draw(text, PixelRect(0, 0, WIDTH * 2, HEIGHT * 2), scale = 2f)
        val halved =
            IntArray(WIDTH * HEIGHT) { index ->
                // A letter starts on a quarter of a pixel, which moves an edge by up to 64 levels
                val x = index % WIDTH * 2
                val y = index / WIDTH * 2
                listOf(twice[x, y], twice[x + 1, y], twice[x, y + 1], twice[x + 1, y + 1]).sumOf { it ushr 24 } / 4
            }
        val off = one.argb.indices.map { abs((one.argb[it] ushr 24) - halved[it]) }
        assertTrue("A pixel is ${off.max()} levels off", off.max() <= 80)
        assertTrue("The pictures are ${off.average()} levels apart", off.average() < 0.5)
    }

    @Test
    fun capitalsUnderlineAndABoxShow() {
        val plain = draw(text("ab", TextLook()), WHOLE)
        val capitals = draw(text("ab", TextLook(capitals = true)), WHOLE)
        assertArrayEquals(draw(text("AB", TextLook()), WHOLE).argb, capitals.argb)
        val lined = draw(text("ab", TextLook(underline = true)), WHOLE)
        assertTrue(lined.inked().bottom > plain.inked().bottom)
        val smiling = draw(text("ab\uD83D\uDE00", TextLook(underline = true)), WHOLE)
        assertEquals(lined.inked().bottom.toFloat(), smiling.inked().bottom.toFloat(), 1f)
        val boxed = text("ab", TextLook(background = TextBackground(rgb = 0x00FF00, on = true)))
        val pixels = draw(boxed, WHOLE)
        assertEquals(boxed.frame.width, pixels.inked().width.toFloat(), 2f)
        assertEquals(0xFF00FF00.toInt(), pixels[pixels.inked().left + 2, pixels.inked().top + 2])
    }

    @Test
    fun aHeavierWeightIsWiderAndAMissingFontFitsItsBox() {
        fun widthAt(look: TextLook) = runBlocking { painter.measure("Censorka", look) }.width
        assertTrue(widthAt(TextLook(weight = 900)) > widthAt(TextLook(weight = 200)))
        assertTrue(widthAt(TextLook(width = 151)) > widthAt(TextLook(width = 25)) * 1.5f)
        val gone = text("Censorka", TextLook(font = TextFont.Phone("No such font"))).let { it.copy(frame = it.frame.copy(width = 80f)) }
        assertTrue(draw(gone, WHOLE).inked().width <= 82)
    }

    private fun difference(
        a: Int,
        b: Int,
    ): Int = (0..24 step 8).maxOf { shift -> if (shift < 24) 0 else abs((a ushr shift and 0xFF) - (b ushr shift and 0xFF)) }

    private companion object {
        const val WIDTH = 400
        const val HEIGHT = 300
        val WHOLE = PixelRect(0, 0, WIDTH, HEIGHT)
        val MIDDLE = Point(200f, 150f)
    }
}
