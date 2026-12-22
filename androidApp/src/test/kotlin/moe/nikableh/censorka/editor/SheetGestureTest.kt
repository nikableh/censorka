package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.StyleTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A drag on a slider moves only the slider, one just beside it moves nothing, and one anywhere else drags the sheet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class SheetGestureTest {
    @get:Rule
    val compose = createComposeRule()

    private var strength by mutableFloatStateOf(0.5f)
    private var dismissals = 0
    private var picks = 0

    private val slider get() = compose.onNodeWithContentDescription(string(R.string.style_strength))
    private val title get() = compose.onNodeWithText(string(R.string.editor_tool_brush))
    private val sheetWindow get() = compose.onNode(isDialog())
    private val handle get() = compose.onNodeWithContentDescription(string(R.string.action_close))

    @Test
    fun aSlantedDragOnASliderMovesItAndNotTheSheet() {
        showStyleSheet()
        SLANTS.forEach { step ->
            strength = 0.5f
            compose.waitForIdle()
            val top = title.top()
            slider.dragSlowly(step)
            // Before the lift, since a sheet dragged a little way settles back open
            assertEquals("the sheet moved with $step", top, title.top())
            assertTrue("the slider stayed at $strength with $step", strength > 0.6f)
            slider.performTouchInput { up() }
            compose.waitForIdle()
            assertEquals(top, title.top())
        }
        assertEquals(0, dismissals)
    }

    @Test
    fun aDragThatStartsDownwardsStillMovesTheSlider() {
        showStyleSheet()
        val top = title.top()
        slider.dragSlowly(Offset(0f, STEP))
        assertEquals("a straight drag down changed the value", 0.5f, strength)
        slider.performTouchInput { repeat(STEPS) { moveBy(Offset(STEP, 0f)) } }
        compose.waitForIdle()
        assertEquals(top, title.top())
        assertTrue("the slider stayed at $strength", strength > 0.6f)
    }

    @Test
    fun aFlickOnASliderKeepsTheSheetOpen() {
        showStyleSheet()
        slider.performTouchInput {
            down(center)
            repeat(4) { moveBy(Offset(60f, 120f), delayMillis = 8) }
            up()
        }
        compose.waitForIdle()
        assertEquals(0, dismissals)
        assertTrue("the slider stayed at $strength", strength > 0.6f)
    }

    @Test
    fun aDragAroundTheSliderLeavesTheSheetOpen() {
        showStyleSheet()
        val top = title.top()
        val label = compose.onNodeWithText(string(R.string.style_strength)).bounds()
        val track = slider.bounds()
        val caps = compose.onNodeWithText(string(R.string.brush_caps)).bounds()
        listOf(
            label.center,
            Offset(label.left + 1f, label.top - 30f),
            Offset(10f, track.center.y),
            Offset(sheetWindow.bounds().right - 10f, track.center.y),
            Offset(track.center.x, caps.top - 5f),
        ).forEach { assertHoldsTheSheet(it, top) }
        assertEquals(0.5f, strength)
        assertEquals(0, dismissals)
    }

    @Test
    fun aDragBetweenTheSliderAndTheStyleCardsLeavesTheSheetOpen() {
        showStyleSheet(StyleTarget.Shapes)
        val title = compose.onNodeWithText(string(R.string.style_title))
        val card = compose.onNode(hasText(string(R.string.style_name_solid)) and isSelectable()).bounds()
        assertHoldsTheSheet(Offset(card.center.x, card.top - 5f), title.top(), title)
        assertEquals(0, dismissals)
    }

    @Test
    fun aDragOnTheRestOfTheSheetMovesIt() {
        showStyleSheet()
        val top = title.top()
        listOf(R.string.editor_tool_brush, R.string.brush_caps_flat, R.string.style_name_smart_fill).forEach { text ->
            val node = compose.onNodeWithText(string(text))
            node.dragSlowly(Offset(0f, STEP))
            assertTrue("the sheet did not follow ${string(text)}", title.top() > top)
            node.performTouchInput {
                // Back up, so that the sheet settles open
                repeat(STEPS) { moveBy(Offset(0f, -STEP)) }
                up()
            }
            compose.waitForIdle()
            assertEquals(top, title.top())
        }
        assertEquals(0, dismissals)
        assertEquals("a drag picked a style or an end cap", 0, picks)
    }

    @Test
    fun aSwipeDownOnAStyleCardShutsTheSheet() {
        showStyleSheet()
        compose.onNodeWithText(string(R.string.style_name_solid)).performTouchInput {
            down(center)
            repeat(4) { moveBy(Offset(0f, 120f), delayMillis = 8) }
            up()
        }
        compose.waitForIdle()
        assertEquals(1, dismissals)
        assertEquals(0, picks)
    }

    @Test
    fun theHandleDragsTheSheetShut() {
        showStyleSheet()
        val top = title.top()
        handle.dragSlowly(Offset(0f, STEP))
        assertTrue("the sheet did not follow the handle", title.top() > top)
        handle.performTouchInput {
            repeat(4) { moveBy(Offset(0f, 200f), delayMillis = 8) }
            up()
        }
        compose.waitForIdle()
        assertEquals(1, dismissals)
    }

    @Test
    fun aTapOnTheHandleShutsTheSheet() {
        showStyleSheet()
        handle.performClick()
        compose.waitForIdle()
        assertEquals(1, dismissals)
    }

    @Test
    fun talkBackDismissesTheSheet() {
        showStyleSheet()
        handle.performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitForIdle()
        assertEquals(1, dismissals)
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-xxhdpi")
    fun contentTallerThanTheWindowScrollsBesideItsSlider() {
        showStyleSheet()
        val start = title.top()
        slider.dragSlowly(Offset(STEP, -2 * STEP))
        assertEquals("a drag on the slider scrolled the sheet", start, title.top())
        assertNotEquals(0.5f, strength)
        slider.performTouchInput { up() }

        title.dragSlowly(Offset(0f, -STEP))
        assertTrue("the content did not scroll", title.top() < start)
        title.performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(0, dismissals)
    }

    @Test
    fun aDragAroundTheSliderStillScrollsASidePanel() {
        show {
            Box(Modifier.height(260.dp)) {
                StyleSheet(
                    state = EditorFixtures.newLayersSheet(RedactionStyle.Blur(strength)),
                    recentColours = emptyList(),
                    showHint = false,
                    actions = StyleSheetActions(),
                    inPanel = true,
                )
            }
        }
        val label = compose.onNodeWithText(string(R.string.style_strength))
        compose.onNodeWithText(string(R.string.style_name_blur)).performTouchInput { swipeUp(durationMillis = 1000) }
        compose.waitForIdle()
        val top = title.top()
        label.dragSlowly(Offset(0f, STEP))
        assertTrue("the panel did not scroll", title.top() > top)
    }

    @Test
    fun aSheetWithoutASliderFollowsADragOnItsContent() {
        show {
            EditorBottomSheet(onDismiss = { dismissals++ }) {
                Text("Title")
                Spacer(Modifier.height(200.dp))
            }
        }
        val title = compose.onNodeWithText("Title")
        val top = title.top()
        title.dragSlowly(Offset(0f, STEP))
        assertTrue(title.top() > top)
    }

    @Test
    fun aSlantedDragOnASliderDoesNotScrollItsPage() {
        var opacity by mutableFloatStateOf(0.5f)
        var releases = 0
        show {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Title")
                Spacer(Modifier.height(400.dp))
                SheetSlider(strength, { strength = it }, "Quality")
                OpacitySlider(opacity, "Opacity", { opacity = it }, { releases++ })
                Spacer(Modifier.height(900.dp))
            }
        }
        val title = compose.onNodeWithText("Title")
        val top = title.top()
        listOf("Quality", "Opacity").forEach { label ->
            val slider = compose.onNodeWithContentDescription(label)
            slider.dragSlowly(Offset(STEP, -2 * STEP))
            assertEquals("the page scrolled under $label", top, title.top())
            slider.performTouchInput { up() }
        }
        compose.waitForIdle()
        assertTrue("$strength and $opacity", strength > 0.6f && opacity > 0.6f)
        assertEquals(1, releases)
    }

    @Test
    fun aTapOnASliderMovesItThere() {
        showStyleSheet()
        // The track is 294 dp beside the pick button, less half the 4 dp handle at each end. Material reports wider bounds for the slider
        slider.performTouchInput { click(center + Offset(870 * 0.25f, 0f)) }
        compose.waitForIdle()
        assertEquals(0.75f, strength, 0.002f)
        slider.performTouchInput { click(center - Offset(870 * 0.5f, 0f)) }
        compose.waitForIdle()
        assertEquals(0f, strength, 0.002f)
    }

    @Test
    fun aSliderRunsTheOtherWayInARightToLeftLayout() {
        show {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SheetSlider(strength, { strength = it }, "Quality")
            }
        }
        compose.onNodeWithContentDescription("Quality").dragSlowly(Offset(STEP, 0f))
        assertTrue("$strength", strength < 0.4f)
    }

    @Test
    fun aCancelledDragKeepsItsLastValueAndIsReleasedOnce() {
        var releases = 0
        show { OpacitySlider(strength, "Opacity", { strength = it }, { releases++ }) }
        val slider = compose.onNodeWithContentDescription("Opacity")
        slider.dragSlowly(Offset(STEP, 0f))
        val last = strength
        assertTrue("$last", last > 0.6f)
        slider.performTouchInput { cancel() }
        compose.waitForIdle()
        assertEquals(last, strength)
        assertEquals(1, releases)
    }

    private fun showStyleSheet(target: StyleTarget = StyleTarget.Brush) =
        show {
            StyleSheet(
                state = EditorFixtures.newLayersSheet(RedactionStyle.Blur(strength), target = target),
                recentColours = emptyList(),
                showHint = false,
                actions =
                    StyleSheetActions(
                        onKindSelect = { picks++ },
                        onStrengthChange = { strength = it },
                        onBrushCapsSelect = { picks++ },
                        onDismiss = { dismissals++ },
                    ),
            )
        }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { CensorkaTheme(darkTheme = false) { content() } }
        compose.waitForIdle()
    }

    /** Steps well under the touch slop, so the direction that passes it first is the one a finger's would be. */
    private fun SemanticsNodeInteraction.dragSlowly(step: Offset) {
        performTouchInput { down(center) }
        performTouchInput { move(step) }
        compose.waitForIdle()
    }

    private fun TouchInjectionScope.move(step: Offset) = repeat(STEPS) { moveBy(step) }

    /** Drags and then flicks down from [point] in the sheet's window, and expects the sheet's [title] to stay at [top]. */
    private fun assertHoldsTheSheet(
        point: Offset,
        top: Float,
        title: SemanticsNodeInteraction = this.title,
    ) {
        sheetWindow.performTouchInput {
            down(point)
            move(Offset(0f, STEP))
        }
        compose.waitForIdle()
        assertEquals("the sheet followed a drag from $point", top, title.top())
        sheetWindow.performTouchInput {
            repeat(4) { moveBy(Offset(0f, 120f), delayMillis = 8) }
            up()
        }
        compose.waitForIdle()
        assertEquals("the sheet followed a flick from $point", top, title.top())
    }

    private fun SemanticsNodeInteraction.bounds(): Rect = fetchSemanticsNode().boundsInRoot

    private fun SemanticsNodeInteraction.top(): Float = fetchSemanticsNode().positionInRoot.y

    private fun string(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private companion object {
        const val STEP = 5f
        const val STEPS = 40

        /** From flatter than the diagonal to well past it, down and up. */
        val SLANTS = listOf(Offset(5f, 3f), Offset(5f, 6f), Offset(5f, 10f), Offset(5f, -10f))
    }
}
