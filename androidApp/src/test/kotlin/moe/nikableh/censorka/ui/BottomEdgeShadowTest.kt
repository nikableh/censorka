package moe.nikableh.censorka.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.get
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.editor.DockedPanel
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A shadow fades to nothing. It never stops while some of it is left, which draws a line round the sheet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class BottomEdgeShadowTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theSheetsShadowFadesOut() {
        showSheet()
        assertFades(sheetWindow().column(x = 0.5f), strongest = 60..115)
    }

    @Test
    fun itFadesOutWhileTheSheetIsDragged() {
        showSheet()
        val close = ApplicationProvider.getApplicationContext<android.content.Context>().getString(R.string.action_close)
        compose.onNodeWithContentDescription(close).performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(0f, 40f)) }
        }
        compose.waitForIdle()
        assertFades(sheetWindow().column(x = 0.5f), strongest = 60..115)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp-xhdpi")
    fun itFadesOutAtTheSidesOfAWideWindow() {
        showSheet()
        val shown = sheetWindow()
        val y = shown.height - 20
        assertFades(List(shown.width / 2) { shown[it, y] ushr 24 }.takeWhile { it < 255 }, strongest = 30..115)
    }

    @Test
    fun theDockedPanelsShadowFadesOut() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.BottomCenter) {
                    DockedPanel { Spacer(Modifier.height(100.dp)) }
                }
            }
        }
        val shown = compose.onRoot().captureToImage().asAndroidBitmap()
        val panelTop = shown.height - (108 * shown.density()).toInt()
        assertFades(List(panelTop) { 255 - (shown[shown.width / 2, it] and 0xFF) }, strongest = 10..33)
    }

    private fun showSheet() =
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                CensorkaBottomSheet(onDismiss = {}) { Spacer(Modifier.height(300.dp)) }
            }
        }

    private fun sheetWindow(): Bitmap = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()

    private fun Bitmap.density() = width / 390f

    /** The opacity from the top edge down to the sheet, which is opaque. */
    private fun Bitmap.column(x: Float): List<Int> = List(height) { this[(width * x).toInt(), it] ushr 24 }.takeWhile { it < 255 }

    private fun assertFades(
        opacity: List<Int>,
        strongest: IntRange,
    ) {
        assertEquals("nothing far from the edge", 0, opacity.first())
        assertTrue("strongest ${opacity.last()}", opacity.last() in strongest)
        val start = opacity.first { it > 0 }
        assertTrue("starts at $start of 255", start <= 1)
        opacity.zipWithNext().forEach { (before, after) -> assertTrue("from $before to $after", after - before in 0..2) }
    }
}
