package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A photo of 160 by 80 under a gain map of 40 by 20, so four pixels to a cell. */
class GainMapCellsTest {
    private val photo = Document(ImageSize(160, 80))

    private fun rectangle(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) = RegionPrimitive.Rectangle(Point((left + right) / 2, (top + bottom) / 2), right - left, bottom - top, 0f)

    private fun region(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(left, top, right, bottom))))

    private suspend fun cells(
        document: Document,
        columns: Int = 40,
        rows: Int = 20,
        pictures: LayerPictures = LayerPictures(),
    ): Set<Pair<Int, Int>> {
        val cells = FakeMaskRasterizer().gainMapCells(document, columns, rows, pictures)
        return cells.indices.filter { cells[it] }.mapTo(HashSet()) { it % columns to it / columns }
    }

    private fun block(
        columns: IntRange,
        rows: IntRange,
    ) = columns.flatMap { column -> rows.map { column to it } }.toSet()

    @Test
    fun aCellCountsWhenOnePixelUnderItIsCoveredAndSoDoTheTwoAround() =
        runTest {
            // From one pixel into column 10 to one pixel into column 15, which a mask as coarse as the cells leaves out
            val document = photo.addLayer(region(43f, 40f, 61f, 44f)).first
            assertEquals(block(8..17, 8..12), cells(document))
        }

    @Test
    fun aStrokeThinnerThanACellLeavesNoGap() =
        runTest {
            val stroke = LayerShape.Stroke.single(listOf(Point(20f, 41f), Point(140f, 41f)), 1f, EndCaps.Round)
            val covered = cells(photo.addLayer(stroke).first)
            assertTrue(block(5..34, 8..12).all { it in covered })
        }

    @Test
    fun hiddenLayersLeaveTheGainMapAsTheyLeaveThePhoto() =
        runTest {
            val (document, layer) = photo.addLayer(region(40f, 40f, 60f, 44f))
            assertEquals(emptySet(), cells(document.updateLayer(layer.id) { it.copy(hidden = true) }))
        }

    @Test
    fun aTextCountsWhereItDrawsAndNotWhereItIsClear() =
        runTest {
            val painter =
                object : TextPainter by FakeTextPainter {
                    override suspend fun draw(
                        text: LayerShape.Text,
                        rect: PixelRect,
                        originX: Float,
                        originY: Float,
                        scale: Float,
                    ) = Pixels(rect.width, rect.height).apply {
                        for (y in 0 until height) for (x in 0 until width) if (rect.left + x < 80) argb[y * width + x] = 1 shl 24
                    }
                }
            val text = LayerShape.Text("words", TextLook(), 40f, rectangle(60f, 32f, 100f, 48f))
            val covered = cells(photo.addLayer(text).first, pictures = LayerPictures(texts = painter))
            assertEquals(block(13..21, 6..13), covered, "The letters end at 80")
        }

    @Test
    fun aGainMapLargerThanThePhotoHasNoHoles() =
        runTest {
            val document = photo.addLayer(region(40f, 40f, 60f, 50f)).first
            val covered = cells(document, 1600, 800)
            assertTrue(block(400..599, 400..499).all { it in covered })
        }

    @Test
    fun thePlainGainAddsNoLight() {
        fun light(
            min: Float,
            max: Float,
            gamma: Float,
        ): Float = exp(ln(min) + (ln(max) - ln(min)) * plainGain(min, max, gamma).pow(gamma))
        assertEquals(0f, plainGain(1f, 4f, 1f))
        assertEquals(1f, light(0.5f, 4f, 1f), 0.001f)
        assertEquals(1f, light(0.25f, 8f, 2.2f), 0.001f)
        assertEquals(0f, plainGain(2f, 4f, 1f), "The least it can add")
        assertEquals(1f, plainGain(0.25f, 0.5f, 1f), "The least it can take")
        assertEquals(0f, plainGain(1f, 1f, 1f))
        assertEquals(0f, plainGain(0f, 0f, 0f))
    }
}
