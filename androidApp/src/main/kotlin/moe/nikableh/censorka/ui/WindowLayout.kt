package moe.nikableh.censorka.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.window.core.layout.WindowSizeClass
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing

/** How the editor arranges itself: sheets over the image, or a side panel next to it. */
enum class WindowLayout { Phone, Wide }

/** The frames' sheets are 390 dp wide, so the side panel is too and their content keeps its drawn width. */
val SidePanelWidth = Layout.editorContentWidth + Layout.screenMargin * 2

/** The editor's toolbar standing at the left of a wide window, with its margins. */
val SideToolbarSpace = Layout.screenMargin + Sizes.bar + Layout.screenMargin

/** Back, the undo, redo and compare pill and Export with the bar's gaps. */
val WideTopBarWidth = Sizes.controlLarge * 4 + ComponentSizes.topBarButtonWidth + Spacing.s6 * 2

/**
 * Wide from the expanded width class up. A phone in landscape is wide too, since a bottom sheet would cover its whole
 * image, as long as the top bar fits between the toolbar and the panel.
 */
@Composable
fun currentWindowLayout(): WindowLayout {
    val size = currentWindowAdaptiveInfoV2().windowSizeClass
    val expanded = size.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    val short = !size.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val bars = WindowInsets.barsAndCutout
    val sides = with(density) { (bars.getLeft(density, direction) + bars.getRight(density, direction)).toDp() }
    val width = LocalWindowInfo.current.containerDpSize.width - sides
    val barFits = width >= SidePanelWidth + SideToolbarSpace + WideTopBarWidth + Layout.screenMargin
    return if (expanded || (short && barFits)) WindowLayout.Wide else WindowLayout.Phone
}

/** The system bars and the camera cutout, which sits at the side of a phone in landscape. */
val WindowInsets.Companion.barsAndCutout: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/** Centres a page's content and caps it at the width Material gives a sheet, clear of bars and cutouts at the sides. */
@OptIn(ExperimentalMaterial3Api::class)
fun Modifier.pageWidth(insets: WindowInsets): Modifier =
    windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))
        .fillMaxWidth()
        .wrapContentWidth(Alignment.CenterHorizontally)
        .widthIn(max = BottomSheetDefaults.SheetMaxWidth)
        .fillMaxWidth()
