package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.OneOffSizes
import moe.nikableh.censorka.theme.Spacing
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The popup that Material fades while a menu opens and closes holds clear room round the menu, so the shadow fades
 * with it instead of being cut to the menu's rectangle.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class EditorMenuTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theRulerMenuPopupLeavesRoomForItsShadow() {
        openRulerMenu()
        val first = compose.onNodeWithText(text(R.string.ruler_type_angle)).fetchSemanticsNode()
        val last = compose.onNodeWithText(text(R.string.ruler_reset)).fetchSemanticsNode()
        val popup = first.root().boundsInRoot
        val inset = with(compose.density) { (OneOffSizes.menuShadowRoom + Spacing.s8).toPx() } - 1f
        val gaps =
            listOf(
                first.boundsInRoot.left - popup.left,
                first.boundsInRoot.top - popup.top,
                popup.right - last.boundsInRoot.right,
                popup.bottom - last.boundsInRoot.bottom,
            )
        assertTrue("$gaps from the popup's edges, want at least $inset", gaps.all { it >= inset })
    }

    @Test
    fun aPressInTheRoomClosesTheMenu() {
        openRulerMenu()
        val typeAngle = text(R.string.ruler_type_angle)
        compose.onNode(isRoot() and hasAnyDescendant(hasText(typeAngle))).performTouchInput { click(Offset(2f, 2f)) }
        compose.waitForIdle()
        compose.onNodeWithText(typeAngle).assertDoesNotExist()
    }

    private fun openRulerMenu() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    BrushOptionsRow(
                        brush = Brush(),
                        imageSize = ImageSize(1000, 1000),
                        snapToLayers = false,
                        onBrushOptionsClick = {},
                        onSnapToLayersClick = {},
                        ruler = RulerOptions(snapStep = null),
                    )
                }
            }
        }
        compose.onNodeWithContentDescription(text(R.string.ruler_actions)).performClick()
        compose.waitForIdle()
    }

    private fun SemanticsNode.root(): SemanticsNode = parent?.root() ?: this

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)
}
