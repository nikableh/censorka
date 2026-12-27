package moe.nikableh.censorka.export

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextDecoration
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.metadata.MetadataKind
import moe.nikableh.censorka.screens.ExportFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.export.ExportWork
import moe.nikableh.censorka.ui.export.MetadataSummary
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.UserMessage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screen calls each callback once per tap, and refused actions say why. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ExportScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var state by mutableStateOf<ExportUiState>(ExportUiState.Loading)
    private val calls = mutableListOf<String>()

    private val actions =
        ExportActions(
            onSaveClick = { calls += "save" },
            onHomeClick = { calls += "home" },
            onFormatSelect = { calls += "format:$it" },
            onPreviewClick = { calls += "preview" },
            onKeepMetadataChange = { calls += "keep:$it" },
            onMetadataRemovedToggle = { calls += "removed" },
        )

    private fun show(initial: ExportUiState.Ready) {
        state = initial
        compose.setContent { CensorkaTheme(darkTheme = false) { ExportScreen(state, thumbnail = null, actions = actions) } }
        compose.waitForIdle()
    }

    private fun text(id: Int) = context.getString(id)

    @Test
    fun saveCopyCallsTheViewModelOnce() {
        show(ready())
        compose.onNodeWithText(text(R.string.export_save_copy)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("save"), calls)
    }

    @Test
    fun homeLeavesOnceAndWaitsForARunningExport() {
        show(ready())
        val home = compose.onNodeWithContentDescription(text(R.string.export_home))
        home.performClick()
        compose.waitForIdle()
        assertEquals(listOf("home"), calls)

        state = saving
        compose.waitForIdle()
        home.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.reason_export_running)).assertExists()
        assertEquals(listOf("home"), calls)
    }

    @Test
    fun theReasonStandsAboveAMessageThatIsUp() {
        show(saving.copy(userMessage = UserMessage(MessageKey.SavedTo, listOf(ALBUM), action = MessageAction.Open)))
        compose.onNodeWithContentDescription(text(R.string.export_home)).performClick()
        compose.waitForIdle()
        val reason = compose.onNodeWithText(text(R.string.reason_export_running)).getBoundsInRoot()
        val message = compose.onNodeWithText(ALBUM, substring = true).getBoundsInRoot()
        assertTrue("The reason ends at ${reason.bottom}, the message starts at ${message.top}", reason.bottom <= message.top)
    }

    @Test
    fun pickingAFormatCallsTheViewModelOnce() {
        show(ready())
        compose.onNodeWithText(text(R.string.settings_format_webp)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("format:${ExportFormat.Webp}"), calls)
    }

    @Test
    fun thePreviewRowOpensThePreview() {
        show(ready())
        compose.onNodeWithText(text(R.string.export_preview_row)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("preview"), calls)
    }

    @Test
    fun theGainMapIsRemovedInEveryFormatButJpeg() {
        val kept = compose.onNodeWithText(text(R.string.export_removed_depth))
        val removed = compose.onNodeWithText(text(R.string.export_removed_hdr))
        show(ExportFixtures.ready(metadataRemovedOpen = true))
        kept.assertExists()
        removed.assertDoesNotExist()
        for (format in listOf(ExportFormat.Png, ExportFormat.Webp)) {
            state = ExportFixtures.ready(metadataRemovedOpen = true).copy(format = format)
            compose.waitForIdle()
            removed.assertExists()
            kept.assertDoesNotExist()
        }
    }

    @Test
    fun keepMetadataTogglesAndCrossesOutWhatItKeeps() {
        show(ExportFixtures.ready(metadataRemovedOpen = true))
        val row = compose.onNodeWithText(text(R.string.export_keep_metadata))
        row.assertIsOff().performClick()
        compose.waitForIdle()
        assertEquals(listOf("keep:true"), calls)

        state = ExportFixtures.ready(metadataRemovedOpen = true, keepMetadata = true)
        compose.waitForIdle()
        row.assertIsOn()
        for (kept in listOf(
            R.string.export_metadata_location,
            R.string.export_metadata_device,
            R.string.export_metadata_dates,
            R.string.export_removed_xmp,
            R.string.export_removed_maker_notes,
            R.string.export_removed_file_name,
        )) {
            assertKept(kept)
        }
        for (removed in listOf(R.string.export_removed_thumbnail, R.string.export_removed_credentials, R.string.export_removed_depth)) {
            assertRemoved(removed)
        }
    }

    @Test
    fun aLocationAndroidRemovedIsNotCrossedOut() {
        val metadata = MetadataSummary(setOf(MetadataKind.Dates), locationHidden = true)
        show(ExportFixtures.ready(metadataRemovedOpen = true, metadata = metadata, keepMetadata = true))
        assertRemoved(R.string.export_metadata_location)
        assertKept(R.string.export_metadata_dates)
    }

    private fun assertKept(item: Int) {
        val node = compose.onNodeWithText(text(item))
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.export_metadata_kept)))
        assertEquals(TextDecoration.LineThrough, node.decoration())
    }

    private fun assertRemoved(item: Int) {
        val node = compose.onNodeWithText(text(item))
        node.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        assertEquals(TextDecoration.None, node.decoration() ?: TextDecoration.None)
    }

    private fun SemanticsNodeInteraction.decoration(): TextDecoration? {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts
            .single()
            .layoutInput.style.textDecoration
    }

    @Test
    fun withoutMetadataTheSwitchSaysWhyAndStaysOff() {
        show(ExportFixtures.ready(metadata = MetadataSummary()))
        compose
            .onNodeWithText(text(R.string.reason_no_metadata))
            .assertIsNotEnabled()
            .assertIsOff()
            .performClick()
        compose.waitForIdle()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun metadataRemovedFoldsWithItsStateSaid() {
        show(ready())
        val title = compose.onNodeWithText(text(R.string.export_metadata_removed))
        title.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.state_collapsed)))
        title.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
        compose.onNodeWithText(text(R.string.export_removed_maker_notes)).assertDoesNotExist()
        title.performClick()
        compose.waitForIdle()
        assertEquals(listOf("removed"), calls)

        state = ExportFixtures.ready(metadataRemovedOpen = true)
        compose.waitForIdle()
        title.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.state_expanded)))
        title.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
        compose.onNodeWithText(text(R.string.export_removed_maker_notes)).assertExists()
    }

    @Test
    fun aRunningExportShowsAToastAboveTheButtonsThatLeavesThemWhereTheyAre() {
        show(ready())
        val reason = text(R.string.reason_export_running)
        val save = compose.onNode(hasClickAction() and hasText(text(R.string.export_save_copy)))
        val before = save.getBoundsInRoot()

        state = saving
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(OUTLASTED_MILLIS)
        compose.waitForIdle()
        save.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, reason))
        val toast = compose.onNodeWithText(reason).assertExists().getBoundsInRoot()
        assertTrue(toast.bottom <= before.top)
        assertEquals(before, save.getBoundsInRoot())

        compose.mainClock.advanceTimeBy(TOAST_MILLIS + FADE_MILLIS)
        compose.onNodeWithText(reason).assertDoesNotExist()

        save.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(reason).assertExists()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun anExportThatEndsAtOnceLeavesTheButtonsAsTheyAre() {
        show(ready())
        val reason = text(R.string.reason_export_running)
        val before = pixels()

        compose.mainClock.autoAdvance = false
        state = saving
        compose.waitForIdle()
        repeat(BRIEF_FRAMES) {
            compose.mainClock.advanceTimeByFrame()
            assertArrayEquals(before, pixels())
        }
        state = ready()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(OUTLASTED_MILLIS)
        assertArrayEquals(before, pixels())
        compose.onNodeWithText(reason).assertDoesNotExist()
    }

    @Test
    fun aTapWhileAnExportHasJustStartedSaysWhyItIsRefused() {
        show(ready())
        compose.mainClock.autoAdvance = false
        state = saving
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()

        compose.onNodeWithText(text(R.string.export_save_copy)).performClick()
        repeat(BRIEF_FRAMES) { compose.mainClock.advanceTimeByFrame() }
        compose.onNodeWithText(text(R.string.reason_export_running)).assertExists()
        assertEquals(emptyList<String>(), calls)
    }

    private fun pixels(): IntArray {
        val shown = compose.onRoot().captureToImage().asAndroidBitmap()
        return IntArray(shown.width * shown.height).also { shown.getPixels(it, 0, shown.width, 0, 0, shown.width, shown.height) }
    }

    private val running = Availability.Unavailable(UnavailableReason.ExportRunning)

    private val saving =
        ExportFixtures
            .ready(
                save = running,
            ).copy(share = running, copy = running, home = running, working = ExportWork.Saving)

    private fun ready() = ExportFixtures.ready()

    private companion object {
        /** Past the wait before a running export shows. */
        const val OUTLASTED_MILLIS = 400L

        /** Longer than the one or two frames that handing over a file the preview made takes. */
        const val BRIEF_FRAMES = 5
        const val TOAST_MILLIS = 2000L
        const val FADE_MILLIS = 500L
        const val ALBUM = "Pictures/Censorka"
    }
}
