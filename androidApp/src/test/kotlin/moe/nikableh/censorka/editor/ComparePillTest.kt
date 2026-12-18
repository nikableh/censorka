package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Original pill shares the zoom chip's line and never covers the chip. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "ru-w360dp-h800dp-xxhdpi")
class ComparePillTest {
    @get:Rule
    val compose = createComposeRule()

    private fun bounds(view: CanvasViewState): Pair<DpRect, DpRect> {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = EditorFixtures.ready(EditorFixtures.idleHistory, tool = EditorTool.None),
                    images = null,
                    comparing = true,
                    viewState = view,
                    actions = EditorActions(),
                )
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        return compose.onNodeWithContentDescription(context.getString(R.string.editor_reset_view)).getUnclippedBoundsInRoot() to
            // The Original button in the options row has the same word
            compose.onNode(hasText(context.getString(R.string.editor_original)) and !hasClickAction()).getUnclippedBoundsInRoot()
    }

    private fun assertOneLine(
        chip: DpRect,
        label: DpRect,
    ) = assertEquals((chip.top + chip.bottom).value / 2, (label.top + label.bottom).value / 2, 1f)

    @Test
    fun thePillSharesTheZoomChipsLine() {
        val (chip, label) = bounds(CanvasViewState())
        assertOneLine(chip, label)
    }

    @Test
    fun theWidestZoomChipPushesThePillAside() {
        val view = CanvasViewState().apply { transformBy(Offset.Zero, Offset.Zero, zoomChange = 40f, rotationChange = -179f) }
        val (chip, label) = bounds(view)
        assertOneLine(chip, label)
        assertTrue("The pill covers the chip: $chip, $label", label.left >= chip.right + 8.dp)
        assertTrue("The pill leaves the screen: $label", label.right <= 360.dp)
    }
}
