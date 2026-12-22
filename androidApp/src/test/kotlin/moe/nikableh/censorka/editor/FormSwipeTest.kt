package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.CropState
import moe.nikableh.censorka.ui.editor.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A swipe up or down on a picked button with two forms flips it once, as a second tap does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class FormSwipeTest {
    @get:Rule
    val compose = createComposeRule()

    private var tool by mutableStateOf(EditorTool.Brush)
    private val picks = mutableListOf<Any>()

    @Test
    fun aSwipeEitherWayOnThePickedBrushSwitchesItOnce() {
        showToolbar()
        brush().performTouchInput { drag(60f) }
        compose.runOnIdle { assertEquals(listOf<Any>(EditorTool.Brush), picks) }
        brush().performTouchInput { drag(-60f) }
        compose.runOnIdle { assertEquals(listOf<Any>(EditorTool.Brush, EditorTool.Brush), picks) }
    }

    @Test
    fun aDragThereAndBackSwitchesOnce() {
        showToolbar()
        brush().performTouchInput { drag(60f, 0f) }
        compose.runOnIdle { assertEquals(listOf<Any>(EditorTool.Brush), picks) }
    }

    @Test
    fun aTapStillSwitchesOnce() {
        showToolbar()
        brush().performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf<Any>(EditorTool.Brush), picks) }
    }

    @Test
    fun aSwipeOnABrushThatIsNotPickedDoesNothing() {
        tool = EditorTool.Hand
        showToolbar()
        brush().performTouchInput { drag(200f) }
        compose.runOnIdle { assertEquals(emptyList<Any>(), picks) }
    }

    @Test
    fun theSideBarTakesTheSwipeWhereItFits() {
        showSideBar(tall = true)
        brush().performTouchInput { drag(-60f) }
        compose.runOnIdle { assertEquals(listOf<Any>(EditorTool.Brush), picks) }
    }

    @Test
    fun theSideBarScrollsInsteadWhereItDoesNotFit() {
        showSideBar(tall = false)
        val before = top(brush())
        brush().performTouchInput { drag(-60f) }
        compose.runOnIdle { assertEquals(emptyList<Any>(), picks) }
        assert(top(brush()) < before) { "The bar did not scroll" }
    }

    @Test
    fun onlyThePickedShapeWithTwoFormsTakesASwipe() {
        var shape by mutableStateOf(SelectionShape.Ellipse)
        show { SelectShapeRow(shape = shape, squareForms = emptySet(), onSelect = { picks += it }) }
        shapeChip(R.string.shape_ellipse).performTouchInput { drag(60f) }
        compose.runOnIdle { assertEquals(listOf<Any>(SelectionShape.Ellipse), picks) }

        shapeChip(R.string.shape_rectangle).performTouchInput { drag(200f) }
        compose.runOnIdle { shape = SelectionShape.Lasso }
        shapeChip(R.string.shape_lasso).performTouchInput { drag(200f) }
        compose.runOnIdle { assertEquals(listOf<Any>(SelectionShape.Ellipse), picks) }
    }

    @Test
    fun aSwipeTurnsThePickedRatio() {
        var crop by mutableStateOf(CropState(CropEdit(ImageSize(400, 300)).withAspect(AspectPreset.FourThree)))
        show {
            CropContent(
                crop = crop,
                imageSize = crop.edit.imageSize,
                source = null,
                actions = CropActions(onAspectSelect = { crop = CropState(crop.edit.withAspect(it)) }),
                hapticTick = false,
            )
        }
        compose.onNodeWithText(text(R.string.aspect_four_three)).performTouchInput { drag(60f) }
        compose.onNodeWithText(text(R.string.aspect_three_four)).performTouchInput { drag(-60f) }
        compose.onNodeWithText(text(R.string.aspect_four_three)).assertExists()
    }

    private fun showToolbar() = show { DockedToolbar(tool, RedactionStyle.Solid(0), ToolbarActions(onToolSelect = { picks += it })) }

    private fun showSideBar(tall: Boolean) =
        show {
            Box(Modifier.height(if (tall) 700.dp else 300.dp)) {
                SideToolbar(tool, RedactionStyle.Solid(0), ToolbarActions(onToolSelect = { picks += it }))
            }
        }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { CensorkaTheme(darkTheme = false) { content() } }
        compose.waitForIdle()
    }

    /** From the middle through each of [stops], in dp below it. 60 is off the button, where a tap would not count. */
    private fun TouchInjectionScope.drag(vararg stops: Float) {
        down(center)
        var from = 0f
        stops.forEach { stop ->
            repeat(STEPS) { moveTo(center.copy(y = center.y + (from + (stop - from) * (it + 1) / STEPS).dp.toPx())) }
            from = stop
        }
        up()
    }

    private fun top(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().positionInRoot.y

    private fun brush() = compose.onNodeWithContentDescription(text(R.string.editor_tool_brush))

    private fun shapeChip(name: Int) = compose.onNodeWithContentDescription(text(name).capitalized())

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private companion object {
        const val STEPS = 10
    }
}
