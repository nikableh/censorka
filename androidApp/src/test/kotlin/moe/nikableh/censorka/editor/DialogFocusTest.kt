package moe.nikableh.censorka.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.EditorDialog
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A dialog that opens over a screen already shown, as they all do, has its first field ready to type in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class DialogFocusTest {
    @get:Rule
    val compose = createComposeRule()

    private var open by mutableStateOf(false)

    private fun assertFocusedOnOpen(dialog: @Composable () -> Unit) {
        compose.setContent { CensorkaTheme(darkTheme = false) { if (open) dialog() } }
        compose.waitForIdle()
        open = true
        compose.waitForIdle()
        compose.onAllNodes(hasSetTextAction()).onFirst().assertIsFocused()
    }

    @Test
    fun rulerAngle() = assertFocusedOnOpen { RulerAngleDialog(EditorDialog.RulerAngle("15", Availability.Available), {}, {}, {}) }

    @Test
    fun growStep() = assertFocusedOnOpen { GrowStepDialog(EditorDialog.GrowStep("8", Availability.Available), {}, {}, {}) }

    @Test
    fun brushSize() = assertFocusedOnOpen { BrushSizeDialog(EditorDialog.BrushSize(false, 1..500, "24"), {}, {}, {}) }

    @Test
    fun renameLayer() =
        assertFocusedOnOpen {
            RenameLayerDialog(EditorDialog.RenameLayer(LayerId(1), LayerRef(LayerKind.Stroke, 1, "Name"), "Name"), {}, {}, {})
        }

    @Test
    fun cropSize() = assertFocusedOnOpen { CropSizeDialog(EditorDialog.CropSize(CropEdit(ImageSize(4032, 3024))), { _, _ -> }, {}, {}, {}) }
}
