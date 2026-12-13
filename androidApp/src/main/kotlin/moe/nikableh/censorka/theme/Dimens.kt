package moe.nikableh.censorka.theme

import androidx.compose.ui.graphics.Color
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
    val styleCardHeight = 100.dp
    val styleCardTile = 52.dp
    val swatchDot = 40.dp
    val swatchSelectedDot = 36.dp
    val sliderTrack = 16.dp
    val sliderHandleWidth = 4.dp
    val menuWidth = 200.dp
    val menuWidthWithSlider = 260.dp
    val sheetRowThumbnail = 40.dp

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

    /** The brush preview box of frame 4, 80 high. */
    val brushPreviewHeight = 80.dp

    /** The saturation and brightness square of frame 33, 160 high. */
    val colourSquareHeight = 160.dp

    /** The knob on frame 33's square, 24 across. */
    val colourKnob = 24.dp

    /** The current and new colour pair of frame 33, 72 wide. Its height is `size.controlLarge`. */
    val colourPairWidth = 72.dp

    /** The loupe circle of frames 16 and 34, 128 across. */
    val loupeDiameter = 128.dp

    /** From the finger to the loupe centre: 104 in frame 16, 120 in frame 34, which fits the readout below the loupe. */
    val loupeOffset = 104.dp
    val eyedropperLoupeOffset = 120.dp

    /** The lime crosshair arms in frame 16's loupe, 28 long. */
    val loupeCrosshair = 28.dp

    /** One source pixel in the eyedropper loupe, frame 34's 8 times zoom. */
    val eyedropperCell = 8.dp

    /** The swatch in the eyedropper readout, 20 across. */
    val readoutSwatch = 20.dp

    /** `elevation.overlay`'s drop shadow under a loupe, 0 10 24 at 0.5 black. The token is CSS only. */
    val loupeShadowY = 10.dp
    val loupeShadowBlur = 24.dp
    val loupeShadow = Color(red = 0, green = 0, blue = 0, alpha = 128)

    /** Frame 16 magnifies the view 2.5 times. */
    const val LOUPE_ZOOM = 2.5f

    /** Frame 5's ruler ticks: a 1 wide minor tick 7 long every 10, and a 2 wide major tick 13 long every 50. */
    val rulerMinorTickSpacing = 10.dp
    val rulerMinorTickLength = 7.dp
    val rulerMajorTickSpacing = 50.dp
    val rulerMajorTickLength = 13.dp

    /** Frame 6's protractor: radius 118, ticks 10 long, the active tick 4 wide and 22 long, a 5 wide ink keyline. */
    val protractorRadius = 118.dp
    val protractorTickLength = 10.dp
    val protractorActiveTickLength = 22.dp
    val protractorActiveTickWidth = 4.dp
    val protractorKeyline = 5.dp

    /** Frame 6's snap readout, 88 wide, its centre 166 from the ruler centre along the angle. */
    val snapReadoutWidth = 88.dp
    val snapReadoutDistance = 166.dp

    /** Frame 18's diamonds at the snapped ends, 10 across. */
    val snapDiamond = 10.dp

    /** Frame 38's end dots, 18 across, and the readout 36 off the line's middle. */
    val matchDot = 18.dp
    val matchReadoutOffset = 36.dp

    /** Dash and gap lengths: protractor baseline 2 and 6, match line 6 and 5, frame 7's connector 3 and 3, trail dots every 7. */
    val protractorDash = 2.dp
    val protractorGap = 6.dp
    val matchDash = 6.dp
    val matchGap = 5.dp
    val connectorDash = 3.dp
    val trailDotGap = 7.dp

    /** Frame 9's selection knobs: 18 across on a corner, 10 across in the middle of a side. */
    val cornerKnob = 18.dp
    val sideKnob = 10.dp

    /** Frame 8's ring on the first polygon corner, where the polygon closes: 28 across, a 2.5 lime line on a 5 ink line. */
    val closeRing = 28.dp
    val closeRingLine = 2.5.dp
    val closeRingKeyline = 5.dp

    /** Frame 10's handles on a selected layer, 16 across, and its outline 3 outside the layer. */
    val layerKnob = 16.dp
    val layerOutlineGap = 3.dp

    /** The name pill of frame 10 has no width. The row scrolls, so this only limits how far a long name pushes the buttons. */
    val layerPillMaxWidth = 160.dp

    /** Frame 21's template tile is 40 by 52. The width is `size.sheetRowThumbnail`, the height has no token. */
    val templateThumbnailHeight = 52.dp

    /** Frame 12's crop handles: corner arms 22 long, side bars 28 long, both 4 thick, just outside the frame. */
    val cropCornerLength = 22.dp
    val cropSideLength = 28.dp
    val cropHandleWidth = 4.dp

    /** Frame 12's straighten ruler, 300 by 36, with minor ticks 12 tall and major ticks 20 tall. */
    val straightenWidth = 300.dp
    val straightenHeight = 36.dp
    val straightenMinorTick = 12.dp
    val straightenMajorTick = 20.dp

    /** Frame 13's redacted thumbnail on the file card, 64 by 86. */
    val exportThumbnailWidth = 64.dp
    val exportThumbnailHeight = 86.dp

    /** The square bullets in frame 13's Always removed list, 6 across with `shape.glyph` corners. */
    val exportBullet = 6.dp
}
