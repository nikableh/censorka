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
    val sidePanelWidth = 390.dp
    val pageMaxWidth = 640.dp
    val topAppBar = 108.dp
    val startContentTop = 116.dp
    val snackbarBottomOffset = 100.dp
    val editorTopBarY = 44.dp
    val editorZoomChipY = 100.dp
    val editorOptionsY = 720.dp
    val editorToolbarY = 772.dp
    val editorBottomInset = 24.dp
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
                "sidePanelWidth" to sidePanelWidth,
                "pageMaxWidth" to pageMaxWidth,
                "topAppBar.height" to topAppBar,
                "start.contentTop" to startContentTop,
                "snackbar.bottomOffset" to snackbarBottomOffset,
            )
}

/** Fixed numbers inside `components` that are not references to other tokens. */
object ComponentSizes {
    val dialogWidth = 328.dp
    val dialogPinningHeight = 288.dp
    val emptyStateArt = 200.dp
    val emptyStateArtWithCard = 140.dp
    val radioRing = 20.dp
    val radioDot = 10.dp
    val topBarButtonWidth = 80.dp
    val badgeMin = 20.dp
    val tooltipHeight = 24.dp
    val toolbarDividerHeight = 24.dp
    val scrollShade = 24.dp
    val brushBarMaxWidth = 480.dp
    val sheetHandleWidth = 32.dp
    val sheetHandleHeight = 4.dp
    val textPane = 420.dp
    val styleCardHeight = 100.dp
    val styleCardTile = 52.dp
    val swatchDot = 40.dp
    val swatchSelectedDot = 36.dp
    val sliderTrack = 16.dp
    val sliderHandleWidth = 4.dp
    val menuWidth = 200.dp
    val menuWidthWithSlider = 260.dp
    val sheetRowThumbnail = 40.dp
    val aboutIcon = 96.dp
    val startCardLead = 52.dp
    val colourSquareHeight = 160.dp
    val colourKnob = 24.dp
    val colourPairWidth = 72.dp
    val readoutSwatch = 20.dp
    val magnifierDiameter = 160.dp
    val magnifierOffset = 144.dp
    val magnifierOffsetWithReadout = 160.dp
    val eyedropperCell = 8.dp
    val magnifierShadowY = 10.dp
    val magnifierShadowBlur = 24.dp
    val rulerMinorTick = 8.dp
    val rulerMajorTick = 14.dp
    val rulerMinorSpacing = 10.dp
    val rulerControl = 32.dp
    val rulerMajorSpacing = 50.dp
    val straightenWidth = 300.dp
    val straightenHeight = 36.dp
    val straightenMinorTick = 12.dp
    val straightenMajorTick = 20.dp
    val cropCellHeight = 60.dp
    val cropCellMinWidth = 66.dp
    val cropCornerLength = 22.dp
    val cropSideLength = 28.dp
    val cropHandleThickness = 4.dp
    val editHandleCorner = 18.dp
    val editHandleLayer = 16.dp
    val editOutlineDash = 6.dp
    val editOutlineGap = 5.dp
    val editOutlineLayerGap = 3.dp
    val imageThumbnail = 96.dp
    val imageThumbnailInDraftRow = 72.dp
    val bullet = 6.dp

    /** How much the drawing magnifier enlarges the view. */
    const val MAGNIFIER_ZOOM = 2.5f

    val magnifierShadow = Color(red = 0, green = 0, blue = 0, alpha = 128)

    val byName: Map<String, Dp>
        get() =
            mapOf(
                "dialog.width" to dialogWidth,
                "dialog.pinningHeight" to dialogPinningHeight,
                "emptyState.art" to emptyStateArt,
                "emptyState.artWithCard" to emptyStateArtWithCard,
                "radio.ring" to radioRing,
                "radio.dot" to radioDot,
                "aboutIcon.size" to aboutIcon,
                "startCard.leadSize" to startCardLead,
                "textSheet.pane" to textPane,
                "colourPicker.squareHeight" to colourSquareHeight,
                "colourPicker.knob" to colourKnob,
                "colourPicker.pairWidth" to colourPairWidth,
                "readoutPill.swatch" to readoutSwatch,
                "magnifier.diameter" to magnifierDiameter,
                "magnifier.offset" to magnifierOffset,
                "magnifier.offsetWithReadout" to magnifierOffsetWithReadout,
                "magnifier.eyedropperZoom" to eyedropperCell,
                "magnifier.shadowY" to magnifierShadowY,
                "magnifier.shadowBlur" to magnifierShadowBlur,
                "ruler.minorTick" to rulerMinorTick,
                "ruler.majorTick" to rulerMajorTick,
                "ruler.control" to rulerControl,
                "ruler.minorSpacing" to rulerMinorSpacing,
                "ruler.majorSpacing" to rulerMajorSpacing,
                "straightenRuler.width" to straightenWidth,
                "straightenRuler.height" to straightenHeight,
                "straightenRuler.minorTick" to straightenMinorTick,
                "straightenRuler.majorTick" to straightenMajorTick,
                "cropCell.height" to cropCellHeight,
                "cropCell.minWidth" to cropCellMinWidth,
                "cropHandle.cornerLength" to cropCornerLength,
                "cropHandle.sideLength" to cropSideLength,
                "cropHandle.thickness" to cropHandleThickness,
                "editHandle.corner" to editHandleCorner,
                "editHandle.layer" to editHandleLayer,
                "editOutline.dash" to editOutlineDash,
                "editOutline.gap" to editOutlineGap,
                "editOutline.layerGap" to editOutlineLayerGap,
                "imageThumbnail.size" to imageThumbnail,
                "imageThumbnail.sizeInDraftRow" to imageThumbnailInDraftRow,
                "bullet.size" to bullet,
                "brushBar.maxWidth" to brushBarMaxWidth,
            )
}

/** Sizes drawn in one place only, from `oneOffSizes`. One that a second place needs becomes a token. */
object OneOffSizes {
    /** Frame 6's snap readout on the zoom chip line, 88 wide. */
    val snapReadoutWidth = 88.dp

    /** The rotate handle's centre, 76 along the ruler from the grip in its middle. */
    val rulerHandleAlong = 76.dp

    /** Frame 18's diamonds at the snapped ends, 10 across. */
    val snapDiamond = 10.dp

    /** Frame 38's readout, 36 off the line's middle. */
    val matchReadoutOffset = 36.dp

    /** Frame 7's connector from the finger to the stroke, dashed 3 and 3. */
    val connectorDash = 3.dp

    /** Frame 8's ring on the first polygon corner, where the polygon closes: 28 across, a 2.5 accent line on a 5 ink line. */
    val closeRing = 28.dp
    val closeRingLine = 2.5.dp
    val closeRingKeyline = 5.dp

    /** The name pill of frame 10 has no width. The row scrolls, so this only limits how far a long name pushes the buttons. */
    val layerPillMaxWidth = 160.dp

    /** Frame 19's lock in the badge on the transform button. */
    val lockBadgeIcon = 14.dp

    /**
     * The gap the brush magnifier keeps between the brush outline and its edge when a wide brush makes it enlarge less, so the
     * outline takes at most half the magnifier and the area round the stroke stays in view.
     */
    val magnifierBrushMargin = 40.dp

    /** Clear room round a menu inside its popup, as far as the level 4 shadow reaches, so the shadow fades with the menu. */
    val menuShadowRoom = 24.dp
}
