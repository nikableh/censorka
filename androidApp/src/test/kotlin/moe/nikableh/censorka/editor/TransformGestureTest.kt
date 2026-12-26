package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.graphics.get
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.LayerTransform
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.TransformControl
import moe.nikableh.censorka.domain.geometry.TransformTab
import moe.nikableh.censorka.domain.geometry.showsOnImage
import moe.nikableh.censorka.domain.geometry.transformed
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.OverlayColors
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.TransformMenu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/** The transform menu's dials, keys and locks, and two fingers on a layer while it is open. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class TransformGestureTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val rectangle = RegionPrimitive.Rectangle(Point(300f, 300f), 200f, 100f)
    private val added =
        EditorFixtures.empty.document.addLayer(LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle))))
    private val document = added.first
    private val layer = added.second
    private val history = EditorFixtures.empty.record(HistoryLabel.AddRegion(layer.ref, SelectionShape.Rectangle), document)
    private val viewState = CanvasViewState()
    private val editState = CanvasEditState()
    private val changes = mutableListOf<LayerTransform>()
    private val moves = mutableListOf<LayerShape>()
    private val calls = mutableListOf<String>()
    private var state by mutableStateOf<EditorUiState.Ready?>(null)
    private var layout = WindowLayout.Phone

    private fun ready(
        menu: TransformMenu?,
        locks: Set<TransformControl> = emptySet(),
        locked: Boolean = false,
        linked: Boolean = false,
    ): EditorUiState.Ready {
        val shown = document.updateLayer(layer.id) { it.copy(locked = locked) }
        val selection = EditorFixtures.layerSelection(shown, layer.id, transform = menu, locks = locks, linked = linked)
        return EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = selection).copy(document = shown)
    }

    private fun show(
        menu: TransformMenu?,
        locks: Set<TransformControl> = emptySet(),
        locked: Boolean = false,
        linked: Boolean = false,
    ) {
        state = ready(menu, locks, locked, linked)
        val actions =
            EditorActions(
                selection =
                    SelectionActions(
                        onLayerTransform = { _: LayerId, change -> changes += change },
                        onLayerChange = { _, shape -> moves += shape },
                        onImageTap = { _, _ -> calls += "tap" },
                    ),
                layers =
                    LayerActions(
                        transform =
                            TransformActions(
                                onTabSelect = { calls += "tab $it" },
                                onLockToggle = { calls += "lock $it" },
                                onLinkToggle = { calls += "link" },
                                onStep = { control, steps -> calls += "$control $steps" },
                                onResetClick = { calls += "reset" },
                            ),
                    ),
            )
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                Column {
                    Spacer(Modifier.height(Sizes.statusBarInset))
                    EditorScreen(
                        state = state!!,
                        images = null,
                        comparing = false,
                        viewState = viewState,
                        editState = editState,
                        actions = actions,
                        layout = layout,
                    )
                }
            }
        }
    }

    private fun string(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun node(id: Int) = compose.onNodeWithContentDescription(string(id))

    /** Drags a dial by [dp] past the touch slop, and rests before the lift unless it [flicks]. */
    private fun dragDial(
        label: Int,
        dp: Float,
        flicks: Boolean = false,
    ) = node(label).performTouchInput {
        down(center)
        moveBy(Offset(if (dp > 0) viewConfiguration.touchSlop else -viewConfiguration.touchSlop, 0f))
        repeat(10) { moveBy(Offset(dp / 10 * DENSITY, 0f)) }
        if (!flicks) advanceEventTime(REST_MILLIS)
        up()
    }

    /** Flicks the X dial and stops the clock while it coasts. */
    private fun flickMidway() {
        show(TransformMenu(TransformTab.X))
        compose.mainClock.autoAdvance = false
        dragDial(R.string.transform_move_x, 100f, flicks = true)
        compose.mainClock.advanceTimeBy(100)
        assertTrue(changes.isEmpty())
    }

    @Test
    fun aFlickedDialCoastsOnAsOneStep() {
        show(TransformMenu(TransformTab.X))
        dragDial(R.string.transform_move_x, 100f, flicks = true)
        compose.waitForIdle()
        assertTrue("${changes.single()}", changes.single().delta.x in 140f..260f)
        assertEquals(0f, changes.single().delta.y, SLACK)
    }

    @Test
    fun aFlickToTheLeftCoastsAsFar() {
        show(TransformMenu(TransformTab.X))
        dragDial(R.string.transform_move_x, -100f, flicks = true)
        compose.waitForIdle()
        assertTrue("${changes.single()}", changes.single().delta.x in -260f..-140f)
    }

    @Test
    fun aDialLetGoOfSlowlyStaysWhereItIs() {
        show(TransformMenu(TransformTab.X))
        dragDial(R.string.transform_move_x, 20f, flicks = true)
        compose.waitForIdle()
        assertEquals(20f, changes.single().delta.x, SLACK)
    }

    @Test
    fun aTouchLandsTheCoastBeforeItsOwnWork() {
        flickMidway()
        compose.onNodeWithText(string(R.string.action_reset)).performTouchInput { down(center) }
        val landed = changes.single().delta.x
        assertTrue("$landed", landed > 100f)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(landed, changes.single().delta.x, 0f)
    }

    @Test
    fun aKeyLandsTheCoast() {
        flickMidway()
        compose.onRoot().performKeyInput { pressKey(Key.R) }
        assertEquals(1, changes.size)
    }

    @Test
    fun closingTheMenuKeepsWhatCoasted() {
        flickMidway()
        state = ready(menu = null)
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        assertTrue(changes.single().delta.x > 100f)
    }

    @Test
    fun aCoastStopsBeforeTheLayerLeavesTheImage() {
        show(TransformMenu(TransformTab.X))
        node(R.string.transform_move_x).performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(-38f * DENSITY, 0f)) }
            up()
        }
        compose.waitForIdle()
        val change = changes.single()
        assertTrue("$change", change.delta.x < -340f)
        assertTrue("$change", layer.shape.transformed(change).showsOnImage(document.imageSize, document.transform))
    }

    @Test
    fun aDialMovesTheLayerAlongOneAxisInWholePixels() {
        show(TransformMenu(TransformTab.X))
        dragDial(R.string.transform_move_x, 40.4f)
        compose.waitForIdle()
        assertEquals(40f, changes.single().delta.x, SLACK)
        assertEquals(0f, changes.single().delta.y, SLACK)
        state = ready(TransformMenu(TransformTab.Y))
        compose.waitForIdle()
        dragDial(R.string.transform_move_y, -30f)
        compose.waitForIdle()
        assertEquals(0f, changes[1].delta.x, SLACK)
        assertEquals(-30f, changes[1].delta.y, SLACK)
    }

    @Test
    fun aDialKeepsItsChangeWhenTheLastMoveIsUnderAPixel() {
        show(TransformMenu(TransformTab.X))
        node(R.string.transform_move_x).performTouchInput {
            down(center)
            moveBy(Offset(viewConfiguration.touchSlop, 0f))
            moveBy(Offset(20f * DENSITY, 0f))
            moveBy(Offset(0.2f * DENSITY, 0f))
            advanceEventTime(REST_MILLIS)
            up()
        }
        compose.waitForIdle()
        assertEquals(20f, changes.single().delta.x, SLACK)
    }

    @Test
    @Config(qualifiers = "ru-w786dp-h360dp-xhdpi")
    fun everyTabShowsItsWholeValueInANarrowCard() {
        layout = WindowLayout.Wide
        assertWholeValues()
    }

    @Test
    @Config(qualifiers = "ru-w360dp-h740dp-xxhdpi")
    fun everyTabShowsItsWholeValueOnANarrowPhone() = assertWholeValues()

    private fun assertWholeValues() {
        show(TransformMenu())
        val large = RegionPrimitive.Rectangle(Point(0f, 0f), 3024f, 4032f)
        for (primitive in listOf(rectangle, large)) {
            val shape = LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitive)))
            val shown = document.updateLayer(layer.id) { it.copy(shape = shape) }
            val (width, height) = primitive.width.toInt() to primitive.height.toInt()
            for ((linked, sizes) in mapOf(true to listOf("$width × $height"), false to listOf("$width", "$height"))) {
                val selection = EditorFixtures.layerSelection(shown, layer.id, transform = TransformMenu(), linked = linked)
                state = ready(TransformMenu()).copy(document = shown, selection = selection)
                compose.waitForIdle()
                for (value in sizes + "0,0°") assertWhole(value)
            }
        }
    }

    private fun assertWhole(value: String) {
        val results = mutableListOf<TextLayoutResult>()
        compose
            .onAllNodesWithText(value, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .forEach { it.config[SemanticsActions.GetTextLayoutResult].action!!(results) }
        assertTrue(value, results.isNotEmpty())
        for (result in results) assertEquals(value, value.length, result.getLineEnd(0, visibleEnd = true))
    }

    @Test
    fun theTabsFollowTheDialBeforeItIsLetGo() {
        show(TransformMenu(TransformTab.Size), linked = true)
        compose.onNodeWithText("200 × 100").assertExists()
        node(R.string.transform_size).performTouchInput {
            down(center)
            moveBy(Offset(viewConfiguration.touchSlop, 0f))
            moveBy(Offset(50f * DENSITY, 0f))
        }
        compose.waitForIdle()
        compose.onNodeWithText("250 × 125").assertExists()
        assertTrue(changes.isEmpty())
        node(R.string.transform_size).performTouchInput {
            advanceEventTime(REST_MILLIS)
            up()
        }
        compose.waitForIdle()
        assertEquals(1.25f, changes.single().scale, SLACK)
    }

    @Test
    fun aSizeDialPulledFarBelowTheLeastTurnsBackAtOnce() {
        show(TransformMenu(TransformTab.Size), linked = true)
        node(R.string.transform_size).performTouchInput {
            down(center)
            moveBy(Offset(-viewConfiguration.touchSlop, 0f))
            repeat(6) { moveBy(Offset(-100f * DENSITY, 0f)) }
            moveBy(Offset(48f * DENSITY, 0f))
        }
        compose.waitForIdle()
        // From 2 by 1, where the thinner side stops
        compose.onNodeWithText("50 × 25").assertExists()
    }

    @Test
    fun aSidesDialChangesThatSideAlone() {
        show(TransformMenu(TransformTab.Height))
        dragDial(R.string.crop_size_height, 30f)
        compose.waitForIdle()
        val after = (layer.shape.transformed(changes.single()) as LayerShape.Region).parts.single().primitive as RegionPrimitive.Rectangle
        assertEquals(200f, after.width, SLACK)
        assertEquals(130f, after.height, SLACK)
        compose.onNodeWithText("130").assertExists()
        // X is 200 too
        compose.onAllNodesWithText("200").assertCountEquals(2)
    }

    @Test
    fun theChainStandsOnlyByTheSizeAndSaysWhetherItIsOn() {
        show(TransformMenu(TransformTab.X), linked = true)
        node(R.string.crop_size_keep_ratio).assertDoesNotExist()
        state = ready(TransformMenu(TransformTab.Size), linked = true)
        compose.waitForIdle()
        node(R.string.crop_size_keep_ratio).assertIsOn().performClick()
        assertEquals(listOf("link"), calls)
        compose.onNodeWithText(string(R.string.transform_width)).assertDoesNotExist()
        state = ready(TransformMenu(TransformTab.Width))
        compose.waitForIdle()
        node(R.string.crop_size_keep_ratio).assertIsOff()
        compose.onNodeWithText(string(R.string.transform_width)).assertIsSelected()
        compose.onNodeWithText(string(R.string.transform_height)).assertExists()
        compose.onNodeWithText(string(R.string.transform_size)).assertDoesNotExist()
    }

    @Test
    fun theAngleDialTurnsClockwiseInTenths() {
        show(TransformMenu(TransformTab.Angle))
        dragDial(R.string.transform_angle, 50f)
        compose.waitForIdle()
        assertEquals(15f, changes.single().degrees, SLACK)
        compose.onNodeWithText("15.0°").assertExists()
    }

    @Test
    fun aDialLeavingMidDragDropsItsChange() {
        show(TransformMenu(TransformTab.X))
        node(R.string.transform_move_x).performTouchInput {
            down(center)
            moveBy(Offset(100f, 0f))
            moveBy(Offset(100f, 0f))
        }
        compose.waitForIdle()
        assertTrue(editState.dragging)
        state = ready(menu = null)
        compose.waitForIdle()
        assertTrue(!editState.dragging)
        assertTrue(changes.isEmpty())
    }

    @Test
    fun eachControlHasItsOwnKeysAndHoldingOneMakesTenSteps() {
        val keys =
            mapOf(
                TransformTab.X to (R.string.transform_left to R.string.transform_right),
                TransformTab.Y to (R.string.transform_up to R.string.transform_down),
                TransformTab.Size to (R.string.transform_shrink to R.string.transform_grow),
                TransformTab.Width to (R.string.transform_narrower to R.string.transform_wider),
                TransformTab.Height to (R.string.transform_shorter to R.string.transform_taller),
                TransformTab.Angle to (R.string.transform_turn_left to R.string.transform_turn_right),
            )
        show(TransformMenu())
        for ((control, pair) in keys) {
            state = ready(TransformMenu(control), linked = control == TransformTab.Size)
            compose.waitForIdle()
            node(pair.first).performClick()
            node(pair.second).performTouchInput { longClick() }
            compose.waitForIdle()
            assertEquals(listOf("$control -1", "$control ${TransformMenu.HELD_STEPS}"), calls)
            calls.clear()
        }
    }

    @Test
    fun tabsLocksAndResetReport() {
        show(TransformMenu(reset = Availability.Available))
        compose.onNodeWithText(string(R.string.transform_x)).assertIsSelected()
        compose.onNodeWithText(string(R.string.transform_angle)).performClick()
        val lock = string(R.string.transform_lock, string(R.string.transform_x))
        compose.onNodeWithContentDescription(lock).assertIsOff().performClick()
        compose.onNodeWithText(string(R.string.action_reset)).performClick()
        assertEquals(listOf("tab Angle", "lock X", "reset"), calls)
        node(R.string.layer_transform).assertExists()

        state = ready(TransformMenu(), locks = setOf(TransformControl.X))
        compose.waitForIdle()
        compose.onNodeWithContentDescription(lock).assertIsOn()
        node(R.string.layer_transform_locked).assertExists()
    }

    @Test
    fun resetWithNothingToPutBackSaysSo() {
        show(TransformMenu())
        compose.onNodeWithText(string(R.string.action_reset)).performClick()
        compose.waitForIdle()
        assertTrue(calls.isEmpty())
        compose.onNodeWithText(string(R.string.reason_nothing_to_reset)).assertExists()
    }

    /** Two fingers 100 source pixels apart on the layer's middle line go to [to]. */
    private fun pinch(vararg to: Pair<Point, Point>) =
        compose.onRoot().performTouchInput {
            down(0, screen(Point(250f, 300f)))
            down(1, screen(Point(350f, 300f)))
            to.forEach { (first, second) ->
                updatePointerTo(0, screen(first))
                updatePointerTo(1, screen(second))
                move()
            }
            up(1)
            moveBy(0, Offset(200f, 200f))
            up(0)
        }

    @Test
    fun twoFingersMoveResizeAndTurnTheLayerWhileTheMenuIsOpen() {
        show(TransformMenu())
        // Twice as far apart, a quarter turn clockwise and 40 to the right
        pinch(Point(300f, 250f) to Point(380f, 350f), Point(340f, 200f) to Point(340f, 400f))
        compose.waitForIdle()
        val change = changes.single()
        assertEquals(2f, change.scale, SLACK)
        assertEquals(90f, change.degrees, SLACK)
        assertEquals(40f, change.delta.x, SLACK)
        assertEquals(0f, change.delta.y, SLACK)
        assertEquals(100, viewState.zoomPercent)
        assertTrue("The finger left on the screen changed the layer", moves.isEmpty())
    }

    @Test
    fun locksHoldTheirPartOfAPinch() {
        show(TransformMenu(), locks = setOf(TransformControl.Size, TransformControl.Angle, TransformControl.Y))
        pinch(Point(340f, 220f) to Point(340f, 420f))
        compose.waitForIdle()
        val change = changes.single()
        assertEquals(1f, change.scale, 0f)
        assertEquals(0f, change.degrees, 0f)
        assertEquals(40f, change.delta.x, SLACK)
        assertEquals(0f, change.delta.y, SLACK)
    }

    @Test
    fun aSecondFingerGoesOnFromWhereTheFirstMovedTheLayer() {
        show(TransformMenu())
        compose.onRoot().performTouchInput {
            down(0, screen(Point(250f, 300f)))
            repeat(5) { moveBy(0, screen(Point(10f, 6f)) - screen(Point.Zero)) }
            down(1, screen(Point(500f, 330f)))
            moveBy(1, Offset(0f, 0f))
        }
        compose.waitForIdle()
        val moved = editState.layers.single().shape as LayerShape.Region
        val centre = (moved.parts.single().primitive as RegionPrimitive.Rectangle).center
        assertEquals(350f, centre.x, SNAP_REACH)
        assertEquals(330f, centre.y, SNAP_REACH)
        compose.onRoot().performTouchInput {
            up(1)
            up(0)
        }
        compose.waitForIdle()
        assertEquals(1, changes.size)
        assertTrue(moves.isEmpty())
    }

    @Test
    fun twoFingersMoveTheViewWithTheMenuClosed() {
        show(menu = null)
        pinch(Point(200f, 300f) to Point(400f, 300f))
        compose.waitForIdle()
        assertTrue(changes.isEmpty())
        assertEquals(200, viewState.zoomPercent)
    }

    @Test
    fun twoFingersBesideTheLayerMoveTheView() {
        show(TransformMenu())
        compose.onRoot().performTouchInput {
            down(0, screen(Point(250f, 500f)))
            down(1, screen(Point(350f, 500f)))
            updatePointerTo(0, screen(Point(200f, 500f)))
            updatePointerTo(1, screen(Point(400f, 500f)))
            move()
            up(1)
            up(0)
        }
        compose.waitForIdle()
        assertTrue(changes.isEmpty())
        assertEquals(200, viewState.zoomPercent)
    }

    @Test
    fun aPinchWithEverythingLockedSaysWhy() {
        show(TransformMenu(), locks = TransformControl.entries.toSet())
        pinch(Point(200f, 300f) to Point(400f, 340f))
        compose.waitForIdle()
        assertTrue(changes.isEmpty())
        assertEquals(100, viewState.zoomPercent)
        compose.onNodeWithText(string(R.string.reason_transform_locked)).assertExists()
    }

    @Test
    fun aPinchOnALockedLayerSaysWhy() {
        show(TransformMenu(), locked = true)
        pinch(Point(200f, 300f) to Point(400f, 340f))
        compose.waitForIdle()
        assertTrue(changes.isEmpty())
        compose.onNodeWithText(string(R.string.reason_layer_locked)).assertExists()
    }

    private fun dragLayer(from: Point) =
        compose.onRoot().performTouchInput {
            down(0, screen(from))
            repeat(10) { moveBy(0, screen(Point(5f, 9f)) - screen(Point.Zero)) }
            up(0)
        }

    /** The colour of the canvas at [source]. */
    private fun colourAt(source: Point): Int {
        compose.waitForIdle()
        val at = screen(source)
        return compose.onRoot().captureToImage().asAndroidBitmap()[at.x.roundToInt(), at.y.roundToInt()]
    }

    /** Whether the frame's top left handle shows on the rectangle as the canvas has it now. */
    private fun frameShows(): Boolean {
        compose.waitForIdle()
        val shape = editState.shapeOf(layer.id, document) as LayerShape.Region
        val now = shape.parts.single().primitive as RegionPrimitive.Rectangle
        return colourAt(now.center - Point(now.width / 2, now.height / 2)) == OverlayColors.accent.toArgb()
    }

    @Test
    fun theFrameGoesOnceADragHasPassedTheSlopAndIsBackOnLift() {
        show(menu = null)
        assertTrue(frameShows())
        compose.onRoot().performTouchInput {
            down(0, screen(Point(300f, 300f)))
            moveBy(0, Offset(viewConfiguration.touchSlop / 2, 0f))
        }
        assertTrue("within the slop", frameShows())
        compose.onRoot().performTouchInput { repeat(5) { moveBy(0, Offset(20f, 30f)) } }
        assertFalse("while the layer moves", frameShows())
        compose.onRoot().performTouchInput { up(0) }
        assertTrue("after the lift", frameShows())
    }

    @Test
    fun aDragALockRefusesKeepsTheFrame() {
        show(TransformMenu(TransformTab.X), locks = setOf(TransformControl.X, TransformControl.Y))
        compose.onRoot().performTouchInput {
            down(0, screen(Point(300f, 300f)))
            repeat(5) { moveBy(0, Offset(20f, 30f)) }
        }
        assertTrue(frameShows())
    }

    @Test
    fun theRotateKnobStaysUnderTheFingerWhileTheRestOfTheFrameGoes() {
        show(menu = null)
        val knob = Point(300f, 250f - 6f - 96f)
        assertEquals(OverlayColors.paper.toArgb(), colourAt(knob))
        val level = Point(300f + 152f, 300f)
        compose.onRoot().performTouchInput {
            down(0, screen(knob))
            moveTo(0, screen(Point(408f, 192f)))
            moveTo(0, screen(level))
        }
        assertEquals(OverlayColors.paper.toArgb(), colourAt(level))
        // A quarter turn takes the top left corner to the top right of the turned box
        assertNotEquals(OverlayColors.accent.toArgb(), colourAt(Point(350f, 200f)))
        compose.onRoot().performTouchInput { up(0) }
        assertEquals(OverlayColors.accent.toArgb(), colourAt(Point(350f, 200f)))
    }

    @Test
    fun twoFingersHideTheFrameToo() {
        show(TransformMenu(TransformTab.X))
        compose.onRoot().performTouchInput {
            down(0, screen(Point(250f, 300f)))
            down(1, screen(Point(350f, 300f)))
            updatePointerTo(0, screen(Point(200f, 340f)))
            updatePointerTo(1, screen(Point(380f, 340f)))
            move()
        }
        assertTrue(editState.hidesFrame)
        assertFalse(frameShows())
    }

    @Test
    fun aCoastingDialKeepsTheFrameAwayUntilItLands() {
        flickMidway()
        compose.mainClock.advanceTimeBy(FRAME_FADE_MILLIS.toLong())
        assertTrue(editState.hidesFrame)
        assertFalse(frameShows())
        compose.mainClock.autoAdvance = true
        assertTrue(frameShows())
    }

    @Test
    fun aRunOfKeyTapsKeepsTheFrameAwayUntilItIsOver() {
        show(TransformMenu(TransformTab.X))
        compose.mainClock.autoAdvance = false
        repeat(3) {
            node(R.string.transform_right).performClick()
            compose.mainClock.advanceTimeBy(KEY_HOLD_MILLIS * 2 / 3)
            assertFalse("tap $it", frameShows())
        }
        compose.mainClock.advanceTimeBy(KEY_HOLD_MILLIS / 2 + FRAME_FADE_MILLIS * 2)
        assertTrue(frameShows())
    }

    @Test
    fun aLockedAxisHoldsAOneFingerMoveWithTheMenuClosed() {
        show(menu = null, locks = setOf(TransformControl.Y))
        dragLayer(Point(300f, 300f))
        compose.waitForIdle()
        val moved = (moves.single() as LayerShape.Region).parts.single().primitive as RegionPrimitive.Rectangle
        assertEquals(350f, moved.center.x, SNAP_REACH)
        assertEquals(300f, moved.center.y, SLACK)
    }

    @Test
    fun aMoveWithBothAxesLockedSaysWhy() {
        show(menu = null, locks = setOf(TransformControl.X, TransformControl.Y))
        dragLayer(Point(300f, 300f))
        compose.waitForIdle()
        assertTrue(moves.isEmpty())
        assertNull(editState.refusedDrag)
        compose.onNodeWithText(string(R.string.reason_transform_locked)).assertExists()
    }

    @Test
    fun lockedSizeAndAngleHaveNoHandlesToDrag() {
        show(menu = null, locks = setOf(TransformControl.Size, TransformControl.Angle))
        // The bottom right corner's handle, just off the layer, moves it now, and nothing is left where the knob was
        dragLayer(Point(402f, 352f))
        compose.waitForIdle()
        val moved = (moves.single() as LayerShape.Region).parts.single().primitive as RegionPrimitive.Rectangle
        assertEquals(200f, moved.width, SLACK)
        dragLayer(Point(300f, 300f - 50f - 6f - 96f))
        compose.waitForIdle()
        assertTrue(changes.isEmpty())
    }

    @Test
    fun aDialOfALockedLayerSaysWhy() {
        show(TransformMenu(), locked = true)
        dragDial(R.string.transform_move_x, 40f)
        compose.waitForIdle()
        assertTrue(changes.isEmpty())
        compose.onNodeWithText(string(R.string.reason_layer_locked)).assertExists()
        assertEquals(UnavailableReason.LayerLocked, (state!!.selection.layer!!.edit as Availability.Unavailable).reason)
    }

    /** A source point where the frames draw the image. */
    private fun screen(source: Point) = Offset((IMAGE_LEFT + source.x / 2) * DENSITY, (IMAGE_TOP + source.y / 2) * DENSITY)

    private companion object {
        const val DENSITY = 3f

        /** Longer than the pause after which a finger counts as still. */
        const val REST_MILLIS = 100L
        const val IMAGE_LEFT = 16f
        const val IMAGE_TOP = 197f
        const val SLACK = 0.1f

        /** 8 dp of snap at the fit's half dp per source pixel. */
        const val SNAP_REACH = 16f
    }
}
