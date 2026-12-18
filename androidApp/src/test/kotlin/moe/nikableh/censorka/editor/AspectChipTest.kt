package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.CropState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A second tap on the picked 4:3 turns its icon and name to 3:4 in step with the form dot, as Rectangle does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class AspectChipTest {
    @get:Rule
    val compose = createComposeRule()

    private val landscape = text(R.string.aspect_four_three)
    private val portrait = text(R.string.aspect_three_four)

    @Test
    fun fourThreeTurnsIntoThreeFourOver200Ms() {
        var crop by mutableStateOf(CropState(CropEdit(ImageSize(400, 300)).withAspect(AspectPreset.FourThree)))
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                CropContent(crop = crop, imageSize = crop.edit.imageSize, source = null, actions = CropActions(), hapticTick = false)
            }
        }
        compose.waitForIdle()
        assertEquals(1, names(landscape))
        assertEquals(0, names(portrait))

        compose.mainClock.autoAdvance = false
        crop = CropState(crop.edit.withAspect(AspectPreset.FourThree))
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(HALFWAY_MILLIS)
        assertEquals(1, names(landscape))
        assertEquals(1, names(portrait))

        compose.mainClock.advanceTimeBy(HALFWAY_MILLIS * 2)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(0, names(landscape))
        assertEquals(1, names(portrait))
    }

    private fun names(name: String): Int = compose.onAllNodesWithText(name, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private companion object {
        const val HALFWAY_MILLIS = 100L
    }
}
