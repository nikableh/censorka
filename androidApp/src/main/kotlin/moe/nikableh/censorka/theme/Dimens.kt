package moe.nikableh.censorka.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The spacing scale from docs/theme-tokens.json `spacing`. */
object Spacing {
    val s0 = 0.dp
    val s2 = 2.dp
    val s4 = 4.dp
    val s6 = 6.dp
    val s8 = 8.dp
    val s10 = 10.dp
    val s12 = 12.dp
    val s14 = 14.dp
    val s16 = 16.dp
    val s20 = 20.dp
    val s24 = 24.dp
    val s28 = 28.dp
    val s32 = 32.dp

    val byName: Map<String, Dp>
        get() =
            mapOf(
                "0" to s0,
                "2" to s2,
                "4" to s4,
                "6" to s6,
                "8" to s8,
                "10" to s10,
                "12" to s12,
                "14" to s14,
                "16" to s16,
                "20" to s20,
                "24" to s24,
                "28" to s28,
                "32" to s32,
            )
}

/** Control heights from `size`. */
object Sizes {
    val pill = 32.dp
    val control = 44.dp
    val controlLarge = 48.dp
    val row = 56.dp
    val bar = 64.dp
    val rowTwoLine = 72.dp
    val statusBarInset = 44.dp
    val bottomInset = 28.dp
    val touchTarget = 48.dp

    val byName: Map<String, Dp>
        get() =
            mapOf(
                "pill" to pill,
                "control" to control,
                "controlLarge" to controlLarge,
                "row" to row,
                "bar" to bar,
                "rowTwoLine" to rowTwoLine,
                "statusBarInset" to statusBarInset,
                "bottomInset" to bottomInset,
                "touchTarget" to touchTarget,
            )
}

/** Icon sizes from `icon`. */
object IconSizes {
    val xsmall = 18.dp
    val small = 20.dp
    val medium = 22.dp
    val large = 24.dp

    val byName: Map<String, Dp>
        get() = mapOf("xsmall" to xsmall, "small" to small, "medium" to medium, "large" to large)
}

/** Stroke widths from `stroke`. */
object Strokes {
    val hairline = 1.dp
    val regular = 2.dp
    val thick = 3.dp
    val overlayKeyline = 1.5.dp

    val byName: Map<String, Dp>
        get() =
            mapOf(
                "hairline" to hairline,
                "regular" to regular,
                "thick" to thick,
                "overlayKeyline" to overlayKeyline,
            )
}

/** Page layout from `layout`. */
object Layout {
    val screenMargin = 16.dp
    val pageMargin = 20.dp
    val topAppBar = 108.dp
    val startContentTop = 116.dp
    val snackbarBottomOffset = 100.dp
    val editorTopBarY = 44.dp
    val editorZoomChipY = 100.dp
    val editorOptionsY = 696.dp
    val editorToolbarY = 752.dp
    val editorBottomInset = 28.dp
    val editorContentWidth = 358.dp

    val byName: Map<String, Dp>
        get() =
            mapOf(
                "editor.topBarY" to editorTopBarY,
                "editor.zoomChipY" to editorZoomChipY,
                "editor.optionsY" to editorOptionsY,
                "editor.toolbarY" to editorToolbarY,
                "editor.bottomInset" to editorBottomInset,
                "editor.contentWidth" to editorContentWidth,
                "screenMargin" to screenMargin,
                "pageMargin" to pageMargin,
                "topAppBar.height" to topAppBar,
                "start.contentTop" to startContentTop,
                "snackbar.bottomOffset" to snackbarBottomOffset,
            )
}

/** Fixed numbers inside `components` that are not references to other tokens. */
object ComponentSizes {
    val dialogWidth = 328.dp
    val emptyStateArt = 200.dp
    val emptyStateArtWithCard = 140.dp
    val radioRing = 20.dp
    val radioDot = 10.dp
    val topBarButtonWidth = 80.dp
    val badgeMin = 20.dp
    val tooltipHeight = 24.dp
    val toolbarSelectedItemWidth = 64.dp
    val toolbarDividerHeight = 24.dp
    val styleGlyph = 28.dp
    val sheetHandleWidth = 32.dp
    val sheetHandleHeight = 4.dp

    val byName: Map<String, Dp>
        get() =
            mapOf(
                "dialog.width" to dialogWidth,
                "emptyState.art" to emptyStateArt,
                "emptyState.artWithCard" to emptyStateArtWithCard,
                "radio.ring" to radioRing,
                "radio.dot" to radioDot,
            )
}

/** Sizes the frames use that no token covers yet. Each one is reported as a spec gap. */
object SpecGaps {
    /** About icon, 96 by 96 in frame 44. */
    val aboutIcon = 96.dp

    /** Start card lead, "52 dp tile" and "52 by 70 thumbnail" in the prose of `components.startCard`. */
    val startCardLead = 52.dp
    val startCardThumbnailHeight = 70.dp

    /** The Original pill of frame 17, 32 high. `size.pill` matches the height, the 10 and 14 side padding has no token pair. */
    val comparePillPaddingStart = 10.dp

    /** The swatch dot in the brush size chip, 14 by 14 in frame 2. */
    val brushDot = 14.dp
}
