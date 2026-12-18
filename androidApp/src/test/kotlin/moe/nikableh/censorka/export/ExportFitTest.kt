package moe.nikableh.censorka.export

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.screens.ExportFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.export.ExportUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * On a 390 by 844 dp phone under the frames' 44 dp status bar, Export with the hidden layer warning shows everything
 * down to the folded Always removed row above the action row, as option E draws it. Open, the list runs under the
 * action row by less than its own height, a short scroll.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ExportFitTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun foldedItFitsWithTheWarningAndQuality() = assertFoldedFits()

    @Test
    @Config(qualifiers = "+ru")
    fun inRussianFoldedItFits() = assertFoldedFits()

    @Test
    fun openItScrollsALittle() {
        show(ExportFixtures.ready(hiddenLayerCount = 1, alwaysRemovedOpen = true))
        val actions = bounds(R.string.export_save_copy)
        val srgb = bounds(R.string.export_srgb)
        val list = bounds(R.string.export_removed_location)
        val overflow = srgb.bottom - actions.top
        assertTrue("The open list runs ${overflow.dp} dp under the actions", overflow > 0f)
        assertTrue("A scroll of ${overflow.dp} dp is longer than the list", overflow < srgb.bottom - list.top)
    }

    private fun assertFoldedFits() {
        show(ExportFixtures.ready(hiddenLayerCount = 1))
        val actions = bounds(R.string.export_save_copy)
        val quality = bounds(R.string.export_quality)
        val removed = bounds(R.string.export_always_removed)
        assertTrue("Quality ends at ${quality.bottom.dp} dp, the actions start at ${actions.top.dp} dp", quality.bottom < actions.top)
        assertTrue(
            "Always removed ends at ${removed.bottom.dp} dp, the actions start at ${actions.top.dp} dp",
            removed.bottom <= actions.top,
        )
    }

    private fun show(state: ExportUiState.Ready) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                Column {
                    Spacer(Modifier.height(Sizes.statusBarInset))
                    ExportScreen(state, thumbnail = null, actions = ExportActions())
                }
            }
        }
        compose.waitForIdle()
    }

    /** The node with [text], merged into its row or button, unclipped, so a part scrolled out of view keeps its place. */
    private fun bounds(text: Int): Rect {
        val node = compose.onNodeWithText(context.getString(text)).fetchSemanticsNode()
        return Rect(node.positionInRoot, node.size.toSize())
    }

    private val Float.dp: Int get() = (this / context.resources.displayMetrics.density).toInt()
}
