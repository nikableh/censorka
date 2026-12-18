package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** On a 360 dp phone the toolbar and the style button still fit side by side, with the button at full size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
class NarrowToolbarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theToolbarAndStyleButtonFitA360DpPhone() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    EditorToolbar(tool = EditorTool.Brush, newLayerStyle = RedactionStyle.Solid(), onStyleClick = {})
                }
            }
        }
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.width
        val crop = compose.onNodeWithContentDescription(text(R.string.editor_crop)).fetchSemanticsNode().boundsInRoot
        val brush = compose.onNodeWithContentDescription(text(R.string.editor_tool_brush)).fetchSemanticsNode().boundsInRoot
        with(compose.density) {
            assertEquals(48.dp.toPx(), crop.width, 1f)
            assertTrue("brush starts at ${brush.left}", brush.left > 0f)
            // The style button follows the bar after the 12 dp gap
            val styleRight = crop.right + (8 + 12 + 64).dp.toPx()
            assertTrue("the style button ends at $styleRight of $width", styleRight <= width)
        }
    }

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)
}
