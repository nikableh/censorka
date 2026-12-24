package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A drag on a locked layer shows the lock reason above the options row, centred over the row and not over the pill. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
class LockReasonTooltipTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theLockReasonIsCentredAboveTheRow() {
        val history = EditorFixtures.fiveLayers
        val document = history.document
        val locked = document.layers.first { it.locked }
        val selection = EditorFixtures.layerSelection(document, locked.id).layer!!
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    LayerOptionsRow(
                        selection = selection,
                        actions = LayerOptionsActions(),
                        modifier = Modifier.testTag(ROW),
                        refusedDrag = UnavailableReason.LayerLocked,
                    )
                }
            }
        }
        compose.waitForIdle()
        val reason = ApplicationProvider.getApplicationContext<Context>().getString(R.string.reason_layer_locked)
        val tooltip = compose.onNodeWithText(reason).fetchSemanticsNode()
        val row = compose.onNodeWithTag(ROW).fetchSemanticsNode()
        val centre = tooltip.positionOnScreen.x + tooltip.size.width / 2f
        val rowCentre = row.positionOnScreen.x + row.size.width / 2f
        val density = compose.density.density
        assertEquals("The row is the phone's width", 360f, row.size.width / density, 1f)
        assertEquals("The reason's centre, in dp", rowCentre / density, centre / density, 1f)
        val bottom = tooltip.positionOnScreen.y + tooltip.size.height
        assertTrue(
            "The reason ends at ${bottom / density} dp, the row starts at ${row.positionOnScreen.y / density}",
            bottom <= row.positionOnScreen.y,
        )
    }

    private companion object {
        const val ROW = "row"
    }
}
