package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.BuiltInFont
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.text.FontTraits
import moe.nikableh.censorka.domain.text.FontWeights
import moe.nikableh.censorka.domain.text.OfferedFont
import moe.nikableh.censorka.render.AndroidFonts
import moe.nikableh.censorka.render.resources
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.FontListState
import moe.nikableh.censorka.ui.editor.FontSource
import moe.nikableh.censorka.ui.editor.TextSheetState
import moe.nikableh.censorka.ui.editor.TextTab
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class TextSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val fonts = AndroidFonts(context.resources, BuiltInFont::resources) { "" }
    private val sliding = FontTraits(FontWeights.Sliding(100..1000), widths = 25..151)
    private val oneOfEach = FontTraits(FontWeights.Steps(listOf(400)))
    private var state by mutableStateOf(sheet())

    private fun sheet(
        words: String = "One line",
        traits: FontTraits = sliding,
        look: TextLook = TextLook(),
    ) = TextSheetState(
        text = LayerShape.Text(words, look, 40f, RegionPrimitive.Rectangle(Point(200f, 200f), 160f, 48f)),
        sizePercent = 6f,
        traits = traits,
    )

    @Test
    fun theSheetKeepsItsHeight() {
        show()
        val top = titleTop(R.string.text_sheet_title)
        TextTab.entries.forEach { tab ->
            compose.runOnIdle { state = state.copy(tab = tab) }
            assertEquals("$tab", top, titleTop(R.string.text_sheet_title), 0.5f)
        }
        FontSource.entries.forEach { source ->
            compose.runOnIdle { state = state.copy(fonts = FontListState(source, emptyList(), emptyList())) }
            assertEquals("$source", top, titleTop(R.string.fonts_title), 0.5f)
        }
    }

    /** The view is placed by the sheet's height, also while the keyboard of the text being typed is on its way out. */
    @Test
    fun aLeavingKeyboardDoesNotRaiseTheSheet() {
        var height = 0
        show(modifier = Modifier.onSizeChanged { height = it.height })
        val rested = height
        val window = checkNotNull(ShadowDialog.getLatestDialog().window)
        val keyboard = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 900)).build()
        compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(window.decorView, keyboard) }
        compose.waitForIdle()
        assertEquals(rested, height)
    }

    @Test
    fun aFontOfOneWeightAndWidthSaysSo() {
        state = sheet(traits = oneOfEach)
        show()
        slider(R.string.text_weight).assertIsNotEnabled()
        compose.onNodeWithText(string(R.string.text_one_weight)).assertExists()
        compose.runOnIdle { state = state.copy(tab = TextTab.Spacing) }
        slider(R.string.text_width).performScrollTo().assertIsNotEnabled()

        compose.runOnIdle { state = sheet().copy(tab = TextTab.Spacing) }
        slider(R.string.text_width).assertIsEnabled()
    }

    @Test
    fun alignmentNeedsTwoLines() {
        state = sheet().copy(tab = TextTab.Spacing)
        show()
        compose.onNodeWithContentDescription(string(R.string.text_align_left)).assertDoesNotExist()
        compose.runOnIdle { state = sheet("One\ntwo").copy(tab = TextTab.Spacing) }
        compose.onNodeWithContentDescription(string(R.string.text_align_centre)).assertIsSelected()
    }

    @Test
    fun anOutlineSwitchedOnKeepsTheRestOfTheLook() {
        val look = TextLook(weight = 700, underline = true)
        state = sheet(look = look).copy(tab = TextTab.Outline)
        val changes = mutableListOf<TextLook>()
        show(TextActions(onLookChange = { changes += it }))
        compose.onNodeWithText(string(R.string.text_on)).performClick()
        assertEquals(listOf(look.copy(outline = look.outline.copy(on = true))), changes)
    }

    @Test
    fun aGoneFontStaysNamedInMyFonts() {
        val gone = TextFont.Added("Gone Font")
        state = sheet(look = TextLook(font = gone)).copy(fontGone = true)
        show()
        compose.onNodeWithText("Gone Font").assertExists()
        compose.onNodeWithText(string(R.string.fonts_gone)).assertExists()
        compose.runOnIdle { state = state.copy(fonts = FontListState(FontSource.Added, emptyList(), emptyList())) }
        compose.onNodeWithText("Gone Font").assertExists()
        compose.onNodeWithContentDescription(context.getString(R.string.fonts_remove, "Gone Font")).assertDoesNotExist()
    }

    @Test
    fun fontsWithoutTheLettersComeLast() {
        val picked = mutableListOf<TextFont>()
        val near = OfferedFont(TextFont.Phone("Near"), oneOfEach, covers = true)
        val far = OfferedFont(TextFont.Phone("Far"), oneOfEach, covers = false)
        state = sheet().copy(fonts = FontListState(FontSource.Phone, phone = listOf(near, far)))
        show(TextActions(fonts = FontActions(onSelect = { picked += it })))
        val heading = compose.onNodeWithText(string(R.string.fonts_no_letters)).fetchSemanticsNode().boundsInRoot
        assertEquals(
            true,
            compose
                .onNodeWithText("Near")
                .fetchSemanticsNode()
                .boundsInRoot.bottom <= heading.top,
        )
        assertEquals(
            true,
            compose
                .onNodeWithText("Far")
                .fetchSemanticsNode()
                .boundsInRoot.top >= heading.bottom,
        )
        compose.onNodeWithText("Near").performClick()
        assertEquals(listOf<TextFont>(near.font), picked)
    }

    @Test
    fun theLastBuiltInFontIsWithinReach() {
        val picked = mutableListOf<TextFont>()
        state = sheet().copy(fonts = FontListState(FontSource.BuiltIn))
        show(TextActions(fonts = FontActions(onSelect = { picked += it })))
        val lobster = string(R.string.fonts_lobster)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(lobster))
        compose.onNodeWithText(lobster).performClick()
        assertEquals(listOf<TextFont>(TextFont.BuiltIn(BuiltInFont.Lobster)), picked)
    }

    private fun show(
        actions: TextActions = TextActions(),
        modifier: Modifier = Modifier,
    ) {
        compose.setContent {
            CensorkaTheme(
                darkTheme = false,
            ) { TextSheet(state, emptyList(), fonts, actions, ColourActions(), onDismiss = {}, modifier = modifier) }
        }
        compose.waitForIdle()
    }

    private fun titleTop(title: Int): Float {
        compose.waitForIdle()
        val node = compose.onNodeWithText(string(title)).fetchSemanticsNode()
        return node.positionOnScreen.y
    }

    private fun slider(label: Int) = compose.onNodeWithContentDescription(string(label))

    private fun string(id: Int) = context.getString(id)
}
