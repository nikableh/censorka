package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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

/** The Original button shares the zoom chip's line, across from it, and gives way to the ruler's angle where both do not fit. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "ru-w360dp-h800dp-xxhdpi")
class OriginalButtonPlaceTest {
    @get:Rule
    val compose = createComposeRule()

    private fun bounds(view: CanvasViewState): Pair<DpRect, DpRect> {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = EditorFixtures.ready(EditorFixtures.idleHistory, tool = EditorTool.Hand),
                    images = null,
                    comparing = false,
                    viewState = view,
                    actions = EditorActions(),
                )
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        return compose.onNodeWithContentDescription(context.getString(R.string.editor_reset_view)).getUnclippedBoundsInRoot() to
            compose.onNodeWithText(context.getString(R.string.editor_original)).getUnclippedBoundsInRoot()
    }

    private fun assertOneLine(
        chip: DpRect,
        label: DpRect,
    ) = assertEquals((chip.top + chip.bottom).value / 2, (label.top + label.bottom).value / 2, 1f)

    @Test
    fun theButtonEndsAtTheMargin() {
        val (chip, label) = bounds(CanvasViewState())
        assertOneLine(chip, label)
        assertEquals(344f, label.right.value, 0.5f)
    }

    @Test
    fun theWidestZoomChipLeavesTheButtonRoom() {
        val view = CanvasViewState().apply { transformBy(Offset.Zero, Offset.Zero, zoomChange = 40f, rotationChange = -179f) }
        val (chip, label) = bounds(view)
        assertOneLine(chip, label)
        assertTrue("The button covers the chip: $chip, $label", label.left >= chip.right + 8.dp)
    }

    @Test
    @Config(qualifiers = "ru-w320dp-h640dp-xxhdpi")
    fun onTheNarrowestPhoneOnlyTheEyeStaysBesideTheWidestZoomChip() {
        val view = CanvasViewState().apply { transformBy(Offset.Zero, Offset.Zero, zoomChange = 40f, rotationChange = -179f) }
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = EditorFixtures.ready(EditorFixtures.idleHistory, tool = EditorTool.Hand),
                    images = null,
                    comparing = false,
                    viewState = view,
                    actions = EditorActions(),
                )
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = context.getString(R.string.editor_original)
        val eye = compose.onNodeWithContentDescription(name).assertHasClickAction().getUnclippedBoundsInRoot()
        val crop = compose.onNodeWithContentDescription(context.getString(R.string.editor_crop)).getUnclippedBoundsInRoot()
        assertTrue("The button covers Crop: $crop, $eye", eye.left >= crop.right + 8.dp)
        assertEquals(304f, eye.right.value, 0.5f)
        assertEquals(48f, (eye.right - eye.left).value, 0.5f)
    }

    @Test
    fun aNarrowWideWindowShowsOnlyTheEyeWhileComparing() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) { Box(Modifier.width(80.dp)) { ComparePill() } }
        }
        val name = ApplicationProvider.getApplicationContext<Context>().getString(R.string.editor_original)
        compose.onNodeWithContentDescription(name).assertIsDisplayed()
        compose.onNodeWithText(name).assertIsNotDisplayed()
    }

    @Test
    fun aReadoutThatDoesNotFitTakesItsPlace() {
        var pill by mutableStateOf(60.dp)
        compose.setContent {
            ZoomRow(
                zoom = { Box(Modifier.size(120.dp, 44.dp)) },
                pill = { Box(Modifier.size(pill, 32.dp).testTag("pill")) },
                startInset = 0.dp,
                modifier = Modifier.width(328.dp),
                end = { Box(Modifier.size(126.dp, 44.dp).testTag("end")) },
            )
        }
        assertEquals(
            328f,
            compose
                .onNodeWithTag("end")
                .getUnclippedBoundsInRoot()
                .right.value,
            0.5f,
        )
        assertTrue(compose.onNodeWithTag("pill").getUnclippedBoundsInRoot().right <= 194.dp)
        compose.runOnIdle { pill = 88.dp }
        compose.onNodeWithTag("end").assertIsNotDisplayed()
        assertEquals(
            128f,
            compose
                .onNodeWithTag("pill")
                .getUnclippedBoundsInRoot()
                .left.value,
            0.5f,
        )
    }
}
