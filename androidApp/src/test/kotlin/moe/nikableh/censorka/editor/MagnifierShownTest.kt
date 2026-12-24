package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.get
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.DarkRoles
import moe.nikableh.censorka.theme.LightRoles
import moe.nikableh.censorka.theme.OverlayColors
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
import moe.nikableh.censorka.ui.editor.StylePick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * When a finger on the image brings up a magnifier, told by its rings. The image is 358 dp wide at 100%, so the default 5
 * percent brush is 17.9 dp wide on screen and a 25 percent one 89.5 dp, past the 75 dp the drawing magnifier can enlarge.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class MagnifierShownTest {
    @get:Rule
    val compose = createComposeRule()

    private val viewState = CanvasViewState()
    private val toolState = CanvasToolState()

    @Test
    fun aSmallBrushShowsIt() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        assertTrue(magnifierShown(ComponentSizes.magnifierOffset))
    }

    @Test
    fun aLargeBrushHidesIt() {
        show(EditorFixtures.ready(EditorFixtures.empty, brush = LargeBrush))
        assertFalse(magnifierShown(ComponentSizes.magnifierOffset))
        assertTrue(toolState.drawing)
    }

    @Test
    fun aSmallBrushInAZoomedInViewHidesIt() {
        show(EditorFixtures.ready(EditorFixtures.empty), zoom = 5f)
        assertFalse(magnifierShown(ComponentSizes.magnifierOffset))
    }

    @Test
    fun aLargeBrushInAZoomedOutViewShowsIt() {
        show(EditorFixtures.ready(EditorFixtures.empty, brush = LargeBrush), zoom = 0.5f)
        assertTrue(magnifierShown(ComponentSizes.magnifierOffset))
    }

    @Test
    fun aRulerStrokeFollowsTheSameRule() {
        show(EditorFixtures.ready(EditorFixtures.empty, ruler = RulerState(isOn = true)))
        assertTrue(magnifierShown(ComponentSizes.magnifierOffset))
    }

    @Test
    fun aRulerStrokeWithALargeBrushHidesIt() {
        show(EditorFixtures.ready(EditorFixtures.empty, brush = LargeBrush, ruler = RulerState(isOn = true)))
        assertFalse(magnifierShown(ComponentSizes.magnifierOffset))
        assertTrue(toolState.drawing)
    }

    @Test
    fun theEyedropperKeepsItsMagnifierWithALargeBrush() {
        show(EditorFixtures.ready(EditorFixtures.empty, brush = LargeBrush, pick = StylePick.Colour), zoom = 4f)
        assertTrue(magnifierShown(ComponentSizes.magnifierOffsetWithReadout))
    }

    @Test
    fun aSecondFingerEndsTheStrokeBeforeTheViewZooms() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        assertTrue(magnifierShown(ComponentSizes.magnifierOffset))
        compose.onRoot().performTouchInput { down(1, finger() + Offset(60.dp.toPx(), 0f)) }
        compose.waitForIdle()
        assertFalse(toolState.drawing)
        assertEquals(1f, viewState.zoom, 0f)
        compose.onRoot().performTouchInput { moveTo(1, finger() + Offset(120.dp.toPx(), 0f)) }
        compose.waitForIdle()
        assertTrue(viewState.zoom > 1f)
        assertFalse(toolState.drawing)
    }

    @Test
    fun offTheImageItHasTheEditorsBackground() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        assertTrue(magnifierShown(ComponentSizes.magnifierOffset))
        assertEquals(LightRoles.canvas.toArgb(), insideTheMagnifier(ComponentSizes.magnifierOffset))
    }

    @Test
    fun offTheImageItHasTheDarkThemesBackground() {
        show(EditorFixtures.ready(EditorFixtures.empty), darkTheme = true)
        assertTrue(magnifierShown(ComponentSizes.magnifierOffset))
        assertEquals(DarkRoles.canvas.toArgb(), insideTheMagnifier(ComponentSizes.magnifierOffset))
    }

    @Test
    fun theEyedroppersMagnifierHasTheSameBackground() {
        show(EditorFixtures.ready(EditorFixtures.empty, pick = StylePick.Colour))
        assertTrue(magnifierShown(ComponentSizes.magnifierOffsetWithReadout))
        assertEquals(LightRoles.canvas.toArgb(), insideTheMagnifier(ComponentSizes.magnifierOffsetWithReadout))
    }

    private fun show(
        state: EditorUiState.Ready,
        zoom: Float = 1f,
        darkTheme: Boolean = false,
    ) {
        viewState.transformBy(Offset.Zero, Offset.Zero, zoom, 0f)
        compose.setContent {
            CensorkaTheme(darkTheme = darkTheme) {
                EditorScreen(
                    state = state,
                    images = null,
                    comparing = false,
                    viewState = viewState,
                    actions = EditorActions(),
                    toolState = toolState,
                )
            }
        }
    }

    /** Puts a finger down and looks for the white and ink rings at the left of a magnifier [offset] above it. */
    private fun magnifierShown(offset: Dp): Boolean {
        compose.onRoot().performTouchInput { down(0, finger()) }
        compose.waitForIdle()
        val radius = ComponentSizes.magnifierDiameter / 2
        return leftOfTheMagnifiersMiddle(radius + Strokes.thick / 2, offset) == OverlayColors.paper.toArgb() &&
            leftOfTheMagnifiersMiddle(radius + Strokes.thick + Strokes.regular / 2, offset) == OverlayColors.ink.toArgb()
    }

    private fun insideTheMagnifier(offset: Dp): Int =
        leftOfTheMagnifiersMiddle(ComponentSizes.magnifierDiameter / 2 - Strokes.regular, offset)

    private fun leftOfTheMagnifiersMiddle(
        reach: Dp,
        offset: Dp,
    ): Int {
        val shown = compose.onRoot().captureToImage().asAndroidBitmap()
        return with(compose.density) {
            shown[(shown.width / 2 - reach.toPx()).toInt(), (shown.height / 2 + (FingerBelowCentre - offset).toPx()).toInt()]
        }
    }

    private fun TouchInjectionScope.finger() = center + Offset(0f, FingerBelowCentre.toPx())

    private companion object {
        val LargeBrush = Brush(sizePercent = 25f)

        /** Clear of the ruler, which lies across the middle of the image. */
        val FingerBelowCentre = 150.dp
    }
}
