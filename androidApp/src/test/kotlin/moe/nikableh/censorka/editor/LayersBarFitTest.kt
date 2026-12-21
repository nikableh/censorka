package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.editor.EditorSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Merge down and Delete under the layer rows fit a 390 dp phone on one line in every language. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class LayersBarFitTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun inEnglish() = assertFits()

    @Test
    @Config(qualifiers = "+ru")
    fun inRussian() = assertFits()

    @Test
    @Config(qualifiers = "+uk")
    fun inUkrainian() = assertFits()

    @Test
    @Config(qualifiers = "+sr")
    fun inSerbian() = assertFits()

    @Test
    @Config(qualifiers = "+b+sr+Latn")
    fun inSerbianLatin() = assertFits()

    private fun assertFits() {
        val history = EditorFixtures.touchingHistory
        val state =
            EditorFixtures.ready(
                history,
                sheet = EditorSheet.Layers,
                currentLayer =
                    history.document.layers
                        .last()
                        .id,
            )
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(state = state, images = null, comparing = false, viewState = CanvasViewState(), actions = EditorActions())
            }
        }
        compose.waitForIdle()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val (merge, delete) =
            listOf(R.string.layers_merge_down, R.string.layers_delete).map { id ->
                val label = compose.onNodeWithText(context.getString(id), useUnmergedTree = true)
                val layouts = mutableListOf<TextLayoutResult>()
                label
                    .fetchSemanticsNode()
                    .config
                    .getOrNull(SemanticsActions.GetTextLayoutResult)!!
                    .action!!(layouts)
                assertEquals(1, layouts.single().lineCount)
                compose.onNodeWithText(context.getString(id)).getBoundsInRoot()
            }
        assertTrue("Merge down starts at ${merge.left}", merge.left >= 20.dp)
        assertEquals(Spacing.s8.value, (delete.left - merge.right).value, 0.5f)
    }
}
