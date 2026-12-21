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
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.lines
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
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

    /** A bar whose right end sits at x = 400, y = 100. */
    private val bar = LayerShape.Stroke.single(listOf(Point(100f, 100f), Point(400f, 100f)), 10f, EndCaps.Round, ruler = true)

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
        withBar: Boolean = false,
    ): Editor {
        var history = History.start(Document(size, transform))
        if (withBar) {
            val (document, layer) = history.document.addLayer(bar)
            history = history.record(HistoryLabel.AddStroke(layer.ref), document)
        }
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), history, hasUnexportedChanges = false))
        drafts.saved.clear()
        val settingsRepository = FakeSettingsRepository(settings)
        val viewModel =
            EditorViewModel(
                drafts,
                Autosaver(drafts, backgroundScope),
                settingsRepository,
                FakeExportCache(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Editor(viewModel, drafts, settingsRepository)
    }

    private suspend fun TestScope.rulerOn(editor: Editor) {
        editor.viewModel.onRulerToggled()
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
            editor.viewModel.onRulerToggled()
            rulerOn(editor)
            assertTrue(editor.ruler().isOn)
            assertEquals(45f, editor.ruler().angleDegrees)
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
            editor.viewModel.onRulerToggled()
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
            editor.viewModel.onStrokeDrawn(listOf(Point(10f, 10f), Point(90f, 10f)), viewScale = 1f)
            advanceUntilIdle()
            assertEquals(0f, editor.ruler().angleDegrees)
            assertTrue(
                editor
                    .ready()
                    .document.layers
                    .isEmpty(),
            )
        }

    @Test
    fun aStrokeWithTheRulerOnIsLockedToItAsOneStep() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor)
            editor.viewModel.onRulerRotated(90f)
            editor.viewModel.onStrokeDrawn(
                listOf(Point(500f, 600f), Point(530f, 500f), Point(520f, 300f)),
                viewScale = 1f,
            )
            advanceUntilIdle()

            val ready = editor.ready()
            val stroke =
                assertIs<LayerShape.Stroke>(
                    ready.document.layers
                        .single()
                        .shape,
                )
            val points = stroke.lines.single()
            assertTrue(stroke.ruler, "A stroke the ruler drew is a bar")
            assertEquals(2, points.size)
            assertEquals(Point(500f, 600f), points[0])
            assertTrue(abs(points[1].x - 500f) < 1e-2f && abs(points[1].y - 300f) < 1e-2f, "${points[1]}")
            assertEquals(1, ready.history.current)
            assertEquals(1, editor.drafts.saved.size)
        }

    @Test
    fun aRulerStrokeFollowsTheRulerAsShownOnAFlippedImage() =
        runTest(dispatcher) {
            val editor = editor(transform = ImageTransform(flipHorizontal = true))
            rulerOn(editor)
            editor.viewModel.onRulerAngleClicked()
            editor.viewModel.onDialogTextChanged("45")
            editor.viewModel.onDialogConfirmed()
            editor.viewModel.onStrokeDrawn(listOf(Point(500f, 500f), Point(400f, 400f)), viewScale = 1f)
            advanceUntilIdle()

            // 45 degrees up and right on screen is up and left on the mirrored source
            val points =
                assertIs<LayerShape.Stroke>(
                    editor
                        .ready()
                        .document.layers
                        .single()
                        .shape,
                ).lines.single()
            assertTrue(abs(points[1].x - 400f) < 1e-2f && abs(points[1].y - 400f) < 1e-2f, "${points[1]}")
        }

    @Test
    fun aVerticalRulerStrokeOnAHalfTurnedImageStaysVertical() =
        runTest(dispatcher) {
            val editor = editor(transform = ImageTransform(quarterTurns = 2, flipVertical = true))
            rulerOn(editor)
            editor.viewModel.onRulerRotated(90f)
            editor.viewModel.onStrokeDrawn(listOf(Point(500f, 300f), Point(520f, 600f)), viewScale = 1f)
            advanceUntilIdle()
            val points =
                assertIs<LayerShape.Stroke>(
                    editor
                        .ready()
                        .document.layers
                        .single()
                        .shape,
                ).lines.single()
            assertTrue(abs(points[1].x - 500f) < 1e-2f && abs(points[1].y - 600f) < 1e-2f, "${points[1]}")
        }

    @Test
    fun aRulerStrokeEndSnapsToALayerWithinTheScreenDistance() =
        runTest(dispatcher) {
            val editor = editor(withBar = true)
            rulerOn(editor)
            // 3 image pixels short of the bar's end at x = 400, inside 8 dp at 2 dp per pixel
            editor.viewModel.onStrokeDrawn(listOf(Point(150f, 300f), Point(397f, 310f)), viewScale = 2f)
            advanceUntilIdle()
            val points =
                assertIs<LayerShape.Stroke>(
                    editor
                        .ready()
                        .document.layers
                        .last()
                        .shape,
                ).lines.single()
            assertEquals(listOf(Point(150f, 300f), Point(400f, 300f)), points)

            editor.viewModel.onStrokeDrawn(listOf(Point(150f, 600f), Point(396f, 600f)), viewScale = 1f)
            advanceUntilIdle()
            val loose =
                assertIs<LayerShape.Stroke>(
                    editor
                        .ready()
                        .document.layers
                        .last()
                        .shape,
                ).lines.single()
            assertEquals(400f, loose[1].x)
        }

    @Test
    fun snapToLayersOffLeavesTheRulerStrokeWhereTheFingerWent() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(snapToLayers = false), withBar = true)
            rulerOn(editor)
            editor.viewModel.onStrokeDrawn(listOf(Point(150f, 300f), Point(397f, 310f)), viewScale = 2f)
            advanceUntilIdle()
            val points =
                assertIs<LayerShape.Stroke>(
                    editor
                        .ready()
                        .document.layers
                        .last()
                        .shape,
                ).lines.single()
            assertEquals(listOf(Point(150f, 300f), Point(397f, 300f)), points)
        }

    @Test
    fun aBrushStrokeWithTheRulerOffIsNeitherLockedNorSnapped() =
        runTest(dispatcher) {
            val editor = editor(withBar = true)
            val line = listOf(Point(150f, 300f), Point(250f, 340f), Point(397f, 310f))
            editor.viewModel.onStrokeDrawn(line, viewScale = 2f)
            advanceUntilIdle()
            assertEquals(
                line,
                assertIs<LayerShape.Stroke>(
                    editor
                        .ready()
                        .document.layers
                        .last()
                        .shape,
                ).lines.single(),
            )
        }

    @Test
    fun aLayerThatRefusesTheBrushTakesABarAboveIt() =
        runTest(dispatcher) {
            val editor = editor()
            rulerOn(editor)
            editor.viewModel.onStrokeDrawn(listOf(Point(100f, 100f), Point(400f, 100f)), viewScale = 1f)
            editor.viewModel.onRulerToggled()
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.LayerIsNotAStroke), editor.ready().draw)
            rulerOn(editor)
            assertEquals(Availability.Available, editor.ready().draw)
            editor.viewModel.onStrokeDrawn(listOf(Point(100f, 600f), Point(400f, 600f)), viewScale = 1f)
            advanceUntilIdle()
            assertEquals(2, editor.ready().layerCount)
        }

    @Test
    fun aBarOffTheShownImageAddsNothing() =
        runTest(dispatcher) {
            val editor = editor(transform = ImageTransform(crop = Rect(540f, 0f, 1080f, 1440f)))
            rulerOn(editor)
            editor.viewModel.onStrokeDrawn(listOf(Point(100f, 300f), Point(300f, 310f)), viewScale = 1f)
            advanceUntilIdle()
            assertTrue(
                editor
                    .ready()
                    .document.layers
                    .isEmpty(),
            )
            assertTrue(editor.drafts.saved.isEmpty())

            // The finger's end is on the image, but the ruler holds the bar at the height where it landed, above it
            editor.viewModel.onStrokeDrawn(listOf(Point(600f, -200f), Point(900f, 300f)), viewScale = 1f)
            advanceUntilIdle()
            assertTrue(editor.drafts.saved.isEmpty())
        }
}
