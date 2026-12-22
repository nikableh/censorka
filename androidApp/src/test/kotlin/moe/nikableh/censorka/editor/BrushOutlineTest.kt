package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.get
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.OverlayColors
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The brush's outline under a finger that draws. The image is 358 dp wide on screen, so a brush of n percent is n times
 * 3.58 dp wide. With no images there is never a live patch, so what shows here did not wait for one.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class BrushOutlineTest {
    @get:Rule
    val compose = createComposeRule()

    private val viewState = CanvasViewState()

    @Test
    fun itFollowsTheFingerAtTheBrushsSize() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        touch { down(0, at(Start)) }
        assertTrue(outlineAt(Start))
        touch { moveTo(0, at(Offset(40f, 180f))) }
        assertTrue(outlineAt(Offset(40f, 180f)))
        assertFalse(outlineAt(Start))
        touch { up(0) }
        assertFalse(outlineAt(Offset(40f, 180f)))
    }

    @Test
    fun itShowsWithTheLoupeOff() {
        show(EditorFixtures.ready(EditorFixtures.empty, loupe = false))
        touch { down(0, at(Start)) }
        assertTrue(outlineAt(Start))
    }

    @Test
    fun itShowsForABrushTooLargeForTheLoupe() {
        show(EditorFixtures.ready(EditorFixtures.empty, brush = Brush(sizePercent = 20f)))
        touch { down(0, at(Start)) }
        assertTrue(outlineAt(Start, percent = 20f))
    }

    @Test
    fun theEraserHasItOnAnEmptyLayerToo() {
        show(EditorFixtures.ready(EditorFixtures.empty, erasing = true))
        touch { down(0, at(Start)) }
        assertTrue(outlineAt(Start))
    }

    /** The stroke comes up from below the band, whose lower edge is 28 dp under its middle, and stops half its width short. */
    @Test
    fun overTheRulerItStandsOnTheEdge() {
        show(EditorFixtures.ready(EditorFixtures.empty, ruler = RulerState(isOn = true)))
        touch { down(0, at(Start)) }
        assertTrue(outlineAt(Start))
        val move = ApplicationProvider.getApplicationContext<Context>().getString(R.string.ruler_move)
        val grip = compose.onNodeWithContentDescription(move).fetchSemanticsNode().boundsInRoot
        val middle =
            (
                grip.center.y -
                    compose
                        .onRoot()
                        .fetchSemanticsNode()
                        .boundsInRoot.center.y
            ) / compose.density.density
        touch { moveTo(0, at(Offset(-60f, middle + 5f))) }
        assertTrue(outlineAt(Offset(-60f, middle + 28f + Brush().sizePercent * 3.58f / 2)))
        assertFalse(outlineAt(Offset(-60f, middle + 5f)))
    }

    @Test
    fun aSecondFingerTakesItAway() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        touch { down(0, at(Start)) }
        assertTrue(outlineAt(Start))
        touch { down(1, at(Offset(60f, 150f))) }
        assertFalse(outlineAt(Start))
    }

    private fun show(state: EditorUiState.Ready) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(state = state, images = null, comparing = false, viewState = viewState, actions = EditorActions())
            }
        }
    }

    private fun touch(gesture: TouchInjectionScope.() -> Unit) {
        compose.onRoot().performTouchInput(gesture)
        compose.waitForIdle()
    }

    /** Whether the white line and the ink one round it lie left of and under [point], in dp from the middle of the screen. */
    private fun outlineAt(
        point: Offset,
        percent: Float = Brush().sizePercent,
    ): Boolean {
        val shown = compose.onRoot().captureToImage().asAndroidBitmap()
        val density = compose.density.density
        val radius = percent * 3.58f / 2

        fun pixel(by: Offset) = (point + by) * density + Offset(shown.width / 2f, shown.height / 2f)

        return listOf(Offset(-1f, 0f), Offset(0f, 1f)).all { side ->
            val white = pixel(side * radius)
            val ink = pixel(side * (radius + Strokes.overlayKeyline.value))
            shown[white.x.toInt(), white.y.toInt()] == OverlayColors.paper.toArgb() &&
                shown[ink.x.toInt(), ink.y.toInt()] == OverlayColors.ink.toArgb()
        }
    }

    private fun TouchInjectionScope.at(point: Offset) = center + Offset(point.x.dp.toPx(), point.y.dp.toPx())

    private companion object {
        /** Clear of the ruler, which lies across the middle of the image. */
        val Start = Offset(-60f, 150f)
    }
}
