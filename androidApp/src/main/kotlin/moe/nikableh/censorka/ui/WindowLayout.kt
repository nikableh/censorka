package moe.nikableh.censorka.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.window.core.layout.WindowSizeClass
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing

/** How the editor arranges itself: sheets over the image, or a side panel next to it. */
enum class WindowLayout { Phone, Wide }

/** The editor's toolbar standing at the left of a wide window, with its margins. */
val SideToolbarSpace = Layout.screenMargin + Sizes.bar + Layout.screenMargin

/** Back, the undo and redo pill and Export with the bar's gaps. */
val WideTopBarWidth = Sizes.controlLarge * 3 + ComponentSizes.topBarButtonWidth + Spacing.s6 * 2

/** Too little height for controls that stay in place above or below what scrolls, as on a phone in landscape. */
@Composable
fun isShortWindow(): Boolean =
    !currentWindowAdaptiveInfoV2().windowSizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)

/**
 * Wide from the expanded width class up. A phone in landscape is wide too, since a bottom sheet would cover its whole
 * image, as long as the top bar fits between the toolbar and the panel.
 */
@Composable
fun currentWindowLayout(): WindowLayout {
    val size = currentWindowAdaptiveInfoV2().windowSizeClass
    val expanded = size.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    val short = isShortWindow()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val left = WindowInsets.sidesBeyond(Layout.screenMargin).getLeft(density, direction)
    val right = WindowInsets.sidesBeyond(Layout.pageMargin).getRight(density, direction)
    val sides = with(density) { (left + right).toDp() }
    val width = LocalWindowInfo.current.containerDpSize.width - sides
    val barFits = width >= Layout.sidePanelWidth + SideToolbarSpace + WideTopBarWidth + Layout.screenMargin
    return if (expanded || (short && barFits)) WindowLayout.Wide else WindowLayout.Phone
}

/** The system bars and the camera cutout, which sits at the side of a phone in landscape. */
val WindowInsets.Companion.barsAndCutout: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/**
 * What stays clear below the last thing on a page: the margin it has at its sides above a navigation bar with buttons.
 * A gesture bar is a pill in an empty inset and reports no tappable element, so the page only stays clear of that inset.
 */
val WindowInsets.Companion.pageBottom: WindowInsets
    @Composable get() =
        tappableElement
            .only(WindowInsetsSides.Bottom)
            .add(WindowInsets(bottom = Layout.screenMargin))
            .union(navigationBars.only(WindowInsetsSides.Bottom))
            .union(WindowInsets(bottom = Sizes.bottomInset))

/**
 * What the bars and the cutout take from a wide window's sides past the [margin] its content keeps there anyway. Next
 * to it the content stands as far from the edge as the larger of the two, not their sum.
 */
@Composable
fun WindowInsets.Companion.sidesBeyond(margin: Dp): WindowInsets =
    barsAndCutout.only(WindowInsetsSides.Horizontal).exclude(WindowInsets(left = margin, right = margin))

/** Centres a page's content and caps its width, clear of bars and cutouts at the sides. */
fun Modifier.pageWidth(insets: WindowInsets): Modifier =
    windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))
        .fillMaxWidth()
        .wrapContentWidth(Alignment.CenterHorizontally)
        .widthIn(max = Layout.pageMaxWidth)
        .fillMaxWidth()
