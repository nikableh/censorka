package moe.nikableh.censorka.ui.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DRAFT_ID
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.font.fakeFontShelf
import moe.nikableh.censorka.data.image.fakeImageAdder
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.RulerPlace
import moe.nikableh.censorka.domain.geometry.assertClose
import moe.nikableh.censorka.domain.geometry.lines
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.render.FakeTextPainter
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.message.MessageKey
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EditorRulerTest {
    private val dispatcher = StandardTestDispatcher()
    private val size = ImageSize(1000, 800)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class Editor(
        val viewModel: EditorViewModel,
        val drafts: FakeDraftRepository,
        val settings: FakeSettingsRepository,
    ) {
        fun ready(): EditorUiState.Ready = assertIs<EditorUiState.Ready>(viewModel.uiState.value)

        fun ruler(): RulerState = ready().ruler
    }

    private suspend fun TestScope.editor(
        settings: Settings = Settings(),
        transform: ImageTransform = ImageTransform(),
    ): Editor {
        val history = History.start(Document(size, transform))
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), history))
        drafts.saved.clear()
        val settingsRepository = FakeSettingsRepository(settings)
        val viewModel =
            EditorViewModel(
                DRAFT_ID,
                drafts,
                Autosaver(drafts, backgroundScope),
                settingsRepository,
                fakeImageAdder(drafts),
                FakeTextPainter,
                fakeFontShelf(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Editor(viewModel, drafts, settingsRepository)
    }

    private suspend fun TestScope.rulerOn(
        editor: Editor,
        viewDegrees: Float = 0f,
    ) {
        editor.viewModel.onRulerToggled(viewDegrees)
        advanceUntilIdle()
    }

    private fun assertAngle(
        expected: Float,
        actual: Float,
    ) {
        assertTrue(abs(expected - actual) < 0.05f, "Expected $expected but was $actual")
    }

    @Test
    fun theRulerTogglesAndKeepsItsAngle() =
        runTest(dispatcher) {
            val editor = editor()
            assertFalse(editor.ruler().isOn)
            rulerOn(editor)
            editor.viewModel.onRulerRotated(47f)
            advanceUntilIdle()
            editor.viewModel.onRulerToggled(viewDegrees = 0f)
            rulerOn(editor)
            assertTrue(editor.ruler().isOn)
            assertEquals(45f, editor.ruler().angleDegrees)
        }

    @Test
    fun theRulerOpensLevelOnATurnedViewWithoutSnapping() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(snapStepDegrees = 15))
            rulerOn(editor, viewDegrees = 7f)
            assertEquals(7f, editor.ruler().angleDegrees)
        }

    @Test
    fun theOpeningAngleGoesTheFullWayRound() =
        runTest(dispatcher) {
            // The view counts its turns past a whole one and below 0
            for ((viewDegrees, angle) in listOf(-20f to 340f, 200f to 200f, 380f to 20f)) {
                val editor = editor()
                rulerOn(editor, viewDegrees)
                assertEquals(angle, editor.ruler().angleDegrees)
            }
        }

    @Test
    fun onlyTheFirstOpeningTakesTheViewsTurn() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor, viewDegrees = 7f)
            editor.viewModel.onRulerToggled(viewDegrees = 40f)
            rulerOn(editor, viewDegrees = 40f)
            assertTrue(editor.ruler().isOn)
            assertEquals(7f, editor.ruler().angleDegrees)
        }

    @Test
    fun aResetRulerStaysLevelWithTheImage() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor, viewDegrees = 7f)
            editor.viewModel.onRulerReset()
            advanceUntilIdle()
            assertEquals(0f, editor.ruler().angleDegrees)
            editor.viewModel.onRulerToggled(viewDegrees = 7f)
            rulerOn(editor, viewDegrees = 7f)
            assertEquals(0f, editor.ruler().angleDegrees)
        }

    @Test
    fun rotatingSnapsToTheStepAndNormalizes() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(snapStepDegrees = 15))
            rulerOn(editor)
            assertEquals(15, editor.ruler().activeSnapStep)
            editor.viewModel.onRulerRotated(37f)
            advanceUntilIdle()
            assertEquals(30f, editor.ruler().angleDegrees)
            // The ruler turns the full way round, so past 180 does not fold back
            editor.viewModel.onRulerRotated(-40f)
            advanceUntilIdle()
            assertEquals(315f, editor.ruler().angleDegrees)
            editor.viewModel.onRulerRotated(268f)
            advanceUntilIdle()
            assertEquals(270f, editor.ruler().angleDegrees)
            editor.viewModel.onRulerRotated(Float.NaN)
            advanceUntilIdle()
            assertEquals(270f, editor.ruler().angleDegrees)
        }

    @Test
    fun resetLaysTheRulerLevelAndEndsMatchAngle() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor)
            editor.viewModel.onRulerRotated(200f)
            editor.viewModel.onMatchAngleClicked()
            advanceUntilIdle()
            editor.viewModel.onRulerReset()
            advanceUntilIdle()
            assertEquals(0f, editor.ruler().angleDegrees)
            assertFalse(editor.ruler().matchingAngle)
            assertTrue(editor.ruler().isOn)
        }

    @Test
    fun rotatingWithSnapOffKeepsTheExactAngle() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor)
            editor.viewModel.onSnapStepSelected(null)
            advanceUntilIdle()
            assertFalse(editor.ruler().angleSnap)
            assertNull(editor.ruler().activeSnapStep)
            editor.viewModel.onRulerRotated(547.5f)
            advanceUntilIdle()
            assertEquals(187.5f, editor.ruler().angleDegrees)
            // Off belongs to the open image, so Settings keep their step
            assertEquals(15, editor.settings.state.value.snapStepDegrees)
        }

    @Test
    fun rotatingDoesNothingWhileTheRulerIsOff() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onRulerRotated(30f)
            advanceUntilIdle()
            assertEquals(0f, editor.ruler().angleDegrees)
        }

    @Test
    fun aStepWritesSettingsAndTurnsSnapBackOnWithoutMovingTheRuler() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor)
            editor.viewModel.onSnapStepSelected(null)
            editor.viewModel.onRulerRotated(7.5f)
            advanceUntilIdle()

            editor.viewModel.onSnapStepSelected(45)
            advanceUntilIdle()
            assertEquals(45, editor.settings.state.value.snapStepDegrees)
            assertEquals(45, editor.ruler().activeSnapStep)
            assertEquals(7.5f, editor.ruler().angleDegrees)

            editor.viewModel.onSnapStepSelected(7)
            advanceUntilIdle()
            assertEquals(45, editor.settings.state.value.snapStepDegrees)
        }

    @Test
    fun aStepThatFailsToSaveStillAppliesToTheOpenImage() =
        runTest(dispatcher) {
            val editor = editor()
            editor.settings.failWrites = true
            editor.viewModel.onSnapStepSelected(5)
            advanceUntilIdle()
            assertEquals(5, editor.ruler().snapStepDegrees)
            assertEquals(MessageKey.SettingsNotSaved, editor.ready().userMessage?.key)
            assertEquals(15, editor.settings.state.value.snapStepDegrees)
        }

    @Test
    fun theTypedAngleAppliesExactlyOnConfirm() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor)
            editor.viewModel.onRulerAngleClicked()
            editor.viewModel.onDialogTextChanged("360")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertIs<EditorDialog.RulerAngle>(editor.ready().dialog)
            assertEquals(0f, editor.ruler().angleDegrees)

            // 37 is off the 15 degree step, and typing is how an exact angle gets set
            editor.viewModel.onDialogTextChanged(" 37 ")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertNull(editor.ready().dialog)
            assertEquals(37f, editor.ruler().angleDegrees)

            editor.viewModel.onRulerAngleClicked()
            advanceUntilIdle()
            assertEquals(EditorDialog.RulerAngle("37", Availability.Available), editor.ready().dialog)
            editor.viewModel.onDialogDismissed()
            advanceUntilIdle()
            assertEquals(37f, editor.ruler().angleDegrees)
        }

    @Test
    fun matchAngleSetsTheExactAngleOfTheLineAndEnds() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor)
            editor.viewModel.onMatchAngleClicked()
            advanceUntilIdle()
            assertTrue(editor.ruler().matchingAngle)

            // Rise 1 in 10, about 5.71 degrees, which snap would have turned into 0 or 5
            editor.viewModel.onMatchAngleFinished(Point(100f, 500f), Point(300f, 480f), viewScale = 1f)
            advanceUntilIdle()
            assertFalse(editor.ruler().matchingAngle)
            assertAngle(5.711f, editor.ruler().angleDegrees)
        }

    @Test
    fun matchAngleIsMeasuredOnTheTurnedImage() =
        runTest(dispatcher) {
            val editor = editor(transform = ImageTransform(quarterTurns = 1))
            rulerOn(editor)
            editor.viewModel.onMatchAngleClicked()
            // A vertical line in the source is level on the turned image
            editor.viewModel.onMatchAngleFinished(Point(100f, 100f), Point(100f, 400f), viewScale = 1f)
            advanceUntilIdle()
            assertAngle(0f, editor.ruler().angleDegrees)
        }

    @Test
    fun aLiftTooCloseOnScreenSaysWhyAndKeepsTheMode() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor)
            editor.viewModel.onRulerRotated(30f)
            editor.viewModel.onMatchAngleClicked()
            // 30 image pixels at a quarter dp each is under the 16 dp minimum
            editor.viewModel.onMatchAngleFinished(Point(100f, 100f), Point(130f, 100f), viewScale = 0.25f)
            advanceUntilIdle()
            assertTrue(editor.ruler().matchingAngle)
            assertEquals(Availability.Unavailable(UnavailableReason.MatchAnglePointsTooClose), editor.ruler().matchAngleLift)
            assertEquals(30f, editor.ruler().angleDegrees)

            editor.viewModel.onMatchAngleFinished(Point(100f, 100f), Point(100f, 300f), viewScale = 0.25f)
            advanceUntilIdle()
            assertFalse(editor.ruler().matchingAngle)
            assertEquals(Availability.Available, editor.ruler().matchAngleLift)
            assertAngle(90f, editor.ruler().angleDegrees)
        }

    @Test
    fun cancelLeavesTheRulerAsItWas() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor)
            editor.viewModel.onRulerRotated(30f)
            editor.viewModel.onMatchAngleClicked()
            editor.viewModel.onMatchAngleFinished(Point(0f, 0f), Point(1f, 0f), viewScale = 1f)
            editor.viewModel.onMatchAngleCancelled()
            advanceUntilIdle()
            assertFalse(editor.ruler().matchingAngle)
            assertEquals(Availability.Available, editor.ruler().matchAngleLift)
            assertEquals(30f, editor.ruler().angleDegrees)
        }

    @Test
    fun matchAngleNeedsTheRulerAndEndsWithIt() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onMatchAngleClicked()
            advanceUntilIdle()
            assertFalse(editor.ruler().matchingAngle)

            rulerOn(editor)
            editor.viewModel.onMatchAngleClicked()
            editor.viewModel.onRulerToggled(viewDegrees = 0f)
            advanceUntilIdle()
            assertFalse(editor.ruler().matchingAngle)
        }

    @Test
    fun strokesAndTwistsWaitWhileMatchingAngle() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor)
            editor.viewModel.onMatchAngleClicked()
            editor.viewModel.onRulerRotated(60f)
            editor.viewModel.onStrokeDrawn(listOf(Point(10f, 10f), Point(90f, 10f)), ruler = null)
            advanceUntilIdle()
            assertEquals(0f, editor.ruler().angleDegrees)
            assertTrue(
                editor
                    .ready()
                    .document.layers
                    .isEmpty(),
            )
        }

    private val place = RulerPlace(Point(500f, 400f), halfHeight = 50f)

    private fun Editor.paths(index: Int = 0) = (ready().document.layers[index].shape as LayerShape.Stroke).paths

    @Test
    fun aStrokeOverTheRulerRunsAlongItsEdgeAtItsOwnAngle() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(defaultBrush = Brush(sizePercent = 5f, caps = EndCaps.Flat)))
            rulerOn(editor)
            editor.viewModel.onRulerRotated(90f)
            // Left of an upright ruler whose left edge is at x 450, with a brush 40 wide
            editor.viewModel.onStrokeDrawn(listOf(Point(300f, 200f), Point(500f, 300f), Point(480f, 600f)), place)
            advanceUntilIdle()

            val path = editor.paths().single()
            assertEquals(Point(300f, 200f), path.points.first())
            assertClose(Point(430f, 600f), path.points.last(), 0.01f)
            assertTrue(path.points.all { it.x <= 430.01f }, "${path.points}")
            assertEquals(90f, abs(path.stampDegrees), 0.01f)
            assertEquals(1, editor.ready().history.current)
            assertEquals(1, editor.drafts.saved.size)
        }

    @Test
    fun strokesWithTheRulerOnJoinTheCurrentLayer() =
        runTest(dispatcher) {
            val editor = editor()
            val free = listOf(Point(100f, 100f), Point(200f, 140f))
            editor.viewModel.onStrokeDrawn(free, ruler = null)
            rulerOn(editor)
            editor.viewModel.onStrokeDrawn(free, place)
            editor.viewModel.onStrokeDrawn(listOf(Point(100f, 390f), Point(300f, 390f)), place)
            advanceUntilIdle()
            assertEquals(1, editor.ready().layerCount)
            assertEquals(3, editor.paths().size)
            assertEquals(free, editor.paths()[1].points)
        }

    @Test
    fun aRegionRefusesTheBrushWithTheRulerOnToo() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onRegionDrawn(RegionPrimitive.Rectangle(Point(400f, 400f), 100f, 50f))
            rulerOn(editor)
            assertEquals(Availability.Unavailable(UnavailableReason.LayerIsNotAStroke), editor.ready().draw)
            editor.viewModel.onStrokeDrawn(listOf(Point(100f, 100f), Point(400f, 100f)), place)
            advanceUntilIdle()
            assertEquals(1, editor.ready().layerCount)
        }
}
