package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.text.FontTraits
import moe.nikableh.censorka.domain.text.OfferedFont

/** The groups of the Text sheet, in the order of its chips. */
enum class TextTab {
    Font,
    Spacing,
    Colour,
    Outline,
    Shadow,
    Background,
}

/** The Text sheet, on the selected text or the one being typed. */
data class TextSheetState(
    val text: LayerShape.Text,
    val tab: TextTab = TextTab.Font,
    /** The text's size as a share of the image's shorter side. */
    val sizePercent: Float,
    /** What the font the letters show in can do. */
    val traits: FontTraits,
    /** The font is not on this phone, so another one stands in for it. */
    val fontGone: Boolean = false,
    /** The list of fonts, which takes the place of the tabs while it is open. */
    val fonts: FontListState? = null,
)

enum class FontSource {
    BuiltIn,
    Phone,
    Added,
}

data class FontListState(
    val source: FontSource,
    /** Null while they are read. Those with letters for the text come first. */
    val phone: List<OfferedFont>? = null,
    /** Null while they are read. */
    val added: List<OfferedFont>? = null,
    /** A file is being copied. */
    val adding: Boolean = false,
    /** The app lets the user pick a file, hands it to [EditorViewModel.onFontFileChosen] and calls [EditorViewModel.onFontFileRequestHandled]. */
    val fileRequest: Boolean = false,
)

val TextFont.source: FontSource
    get() =
        when (this) {
            is TextFont.BuiltIn -> FontSource.BuiltIn
            is TextFont.Phone -> FontSource.Phone
            is TextFont.Added -> FontSource.Added
        }
