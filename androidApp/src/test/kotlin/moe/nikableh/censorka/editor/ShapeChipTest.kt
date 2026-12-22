package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A second tap on Rectangle changes its name, icon and width in step with the form dot, not at once. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ShapeChipTest {
    @get:Rule
    val compose = createComposeRule()

    private val rectangle = text(R.string.shape_rectangle).capitalized()
    private val square = text(R.string.shape_square).capitalized()

    @Test
    fun rectangleTurnsIntoSquareOver200Ms() {
        var forms by mutableStateOf(emptySet<SelectionShape>())
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                SelectShapeRow(shape = SelectionShape.Rectangle, squareForms = forms, onSelect = {})
            }
        }
        compose.waitForIdle()
        val before = chipWidth(rectangle)

        compose.mainClock.autoAdvance = false
        forms = setOf(SelectionShape.Rectangle)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(HALFWAY_MILLIS)
        assertEquals(1, names(rectangle))
        assertEquals(1, names(square))
        val halfway = chipWidth(square)

        compose.mainClock.advanceTimeBy(HALFWAY_MILLIS * 2)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(0, names(rectangle))
        assertEquals(1, names(square))
        val after = chipWidth(square)
        assertTrue("$before > $halfway > $after", halfway < before && halfway > after)
    }

    /** Rectangle and Ellipse end with the form dots. Lasso and Polygon have none. */
    @Test
    fun everyUnselectedShapeHasOneWidth() {
        var shape by mutableStateOf(SelectionShape.Rectangle)
        compose.setContent {
            CensorkaTheme(darkTheme = false) { SelectShapeRow(shape = shape, squareForms = emptySet(), onSelect = {}) }
        }
        val labels = listOf(R.string.shape_rectangle, R.string.shape_ellipse, R.string.shape_lasso, R.string.shape_polygon)
        SelectionShape.entries.forEachIndexed { picked, option ->
            shape = option
            compose.waitForIdle()
            val widths = labels.filterIndexed { index, _ -> index != picked }.map { chipWidth(text(it).capitalized()) }
            widths.forEach { assertEquals("with $option picked", 58f * compose.density.density, it, 1f) }
        }
    }

    private fun names(name: String): Int = compose.onAllNodesWithText(name, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun chipWidth(name: String): Float =
        compose
            .onNodeWithContentDescription(name)
            .fetchSemanticsNode()
            .boundsInRoot.width

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private companion object {
        const val HALFWAY_MILLIS = 100L
    }
}
