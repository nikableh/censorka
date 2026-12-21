package moe.nikableh.censorka.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import kotlinx.coroutines.CompletableDeferred
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.PixelRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Which patch the canvas draws as a finger draws, lifts and its previews land. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class LivePatchTest {
    @get:Rule
    val compose = createComposeRule()

    private val empty = Document(ImageSize(100, 100))
    private val one = empty.plusStroke(20f)
    private val two = one.plusStroke(60f)

    private val editState = CanvasEditState()
    private var recorded by mutableStateOf(empty)
    private var previewed by mutableStateOf(empty)
    private var live by mutableStateOf<Document?>(null)
    private var shown: Document? = null
    private var patch: LivePatch? = null

    /** The documents patches were made from and for, in order. */
    private val asked = mutableListOf<Pair<Document, Document>>()

    /** While set, a patch waits for it, as a render does. */
    private var running: CompletableDeferred<Unit>? = null

    private val pixels =
        object : EditorPixels by EditorPixels.None {
            override suspend fun livePatch(
                from: Document,
                to: Document,
                visible: PixelRect,
                screenScale: Float,
            ): LivePatch {
                asked += from to to
                running?.await()
                return LivePatch(ImageBitmap(1, 1), Rect(0f, 0f, 1f, 1f))
            }
        }

    @Test
    fun aStrokeShowsUntilThePreviewHasIt() {
        show()
        assertNull(patch)
        live = one
        compose.waitForIdle()
        val drawn = patch
        assertEquals(listOf(empty to one), asked)

        // The lift asks for no new patch, before the ViewModel records the stroke or after
        editState.committed = CommittedEdit(one, over = empty)
        live = null
        compose.waitForIdle()
        assertSame(drawn, patch)
        recorded = one
        compose.waitForIdle()
        assertSame(drawn, patch)
        assertNull(editState.committed)

        previewed = one
        compose.waitForIdle()
        assertNull(patch)
        assertEquals(1, asked.size)
    }

    @Test
    fun aStrokeInProgressKeepsItsPatchWhenThePreviewOfTheLastOneLands() {
        recorded = one
        live = two
        show()
        val drawn = patch
        running = CompletableDeferred()
        previewed = one
        compose.waitForIdle()
        assertSame(drawn, patch)
        assertEquals(listOf(empty to two, one to two), asked)
    }

    @Test
    fun aCancelledStrokeTakesItsPatchAlong() {
        show()
        live = one
        compose.waitForIdle()
        live = null
        compose.waitForIdle()
        assertNull(patch)
    }

    @Test
    fun anUndoneStrokeDoesNotComeBackWithTheNextOne() {
        show()
        live = one
        compose.waitForIdle()
        val undone = patch
        recorded = one
        live = null
        compose.waitForIdle()
        assertSame(undone, patch)

        recorded = empty
        compose.waitForIdle()
        assertNull(patch)
        running = CompletableDeferred()
        live = empty.plusStroke(60f)
        compose.waitForIdle()
        assertNull(patch)
    }

    @Test
    fun aRefusedStrokeGivesWay() {
        show()
        compose.mainClock.autoAdvance = false
        Snapshot.withMutableSnapshot { editState.committed = CommittedEdit(one, over = empty) }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(one, shown)
        compose.mainClock.advanceTimeBy(6_000)
        assertEquals(empty, shown)
        assertNull(patch)
    }

    private fun show() {
        val image = ImageBitmap(1, 1)
        compose.setContent {
            val target = shownDocument(recorded, live, editState)
            shown = target
            patch = rememberLivePatch(EditorImages(image, image, previewed), target, PixelRect(0, 0, 100, 100), 1f, pixels)
        }
        compose.waitForIdle()
    }

    private fun Document.plusStroke(y: Float): Document =
        addLayer(
            LayerShape.Stroke.single(listOf(Point(10f, y), Point(90f, y)), 10f, EndCaps.Round, style = RedactionStyle.Blur(0.5f)),
        ).first
}

/** The stroke the finger last handed to the ViewModel, as the canvas shows it until it is recorded. */
internal fun CanvasEditState.drawnStroke(): StrokePath? =
    committed
        ?.document
        ?.layers
        ?.lastOrNull()
        ?.let { it.shape as? LayerShape.Stroke }
        ?.paths
        ?.lastOrNull()
