package moe.nikableh.censorka.editor

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalDensity
import moe.nikableh.censorka.theme.FORM_SLIDE_MILLIS
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.PanelShadow
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.StandardEasing
import moe.nikableh.censorka.ui.BottomEdgeShadow
import kotlin.math.floor

/** Between the panel's edge, its options row and its tool row. */
private val PanelGap = Layout.editorToolbarY - Layout.editorOptionsY - Sizes.control

/** A 44 dp control is laid out in its 48 dp hit area, which takes 2 dp of the gap on each side. */
internal val HitGap = PanelGap - (Sizes.touchTarget - Sizes.control) / 2

/** How tall the panel is over the navigation bar with an options row. The image stays clear of this whatever it holds. */
internal val PanelHeight = PanelGap + Sizes.control + PanelGap + Sizes.controlLarge

/** What the panel keeps clear at the bottom and the sides: the navigation bar, or a gap where the window has none. */
internal val panelInsets: WindowInsets
    @Composable get() = WindowInsets.navigationBars.union(WindowInsets(bottom = PanelGap))

/**
 * `components.editorPanel`: the panel on a phone's bottom edge, which runs under the navigation bar. Its lowest row
 * stays in place while the panel changes height.
 */
@Composable
internal fun DockedPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    PanelSurface(modifier) {
        Column(
            modifier =
                Modifier
                    .animateContentSize(tween(FORM_SLIDE_MILLIS, easing = StandardEasing), Alignment.BottomCenter)
                    .windowInsetsPadding(panelInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

/** `components.editorPanel` without its content. */
@Composable
internal fun PanelSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .drawWithCache {
                    val shadow =
                        BottomEdgeShadow(
                            PanelShadow.offsetY.toPx(),
                            PanelShadow.blur.toPx(),
                            Radii.largeIncreased.toPx(),
                            PanelShadow.color,
                        )
                    onDrawBehind { with(shadow) { draw(size) } }
                },
        shape = PanelShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        content = content,
    )
}

/**
 * What a tool or a mode shows over the panel's [tools]: [options] at the options row's height or more, and [transform]
 * above it, which scrolls in a window too short for it. Without either the panel is the tools alone.
 */
@Composable
internal fun ColumnScope.PanelRows(
    options: (@Composable () -> Unit)?,
    transform: (@Composable () -> Unit)?,
    tools: @Composable () -> Unit,
) {
    if (transform != null) {
        Box(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = Layout.screenMargin, end = Layout.screenMargin, top = Spacing.s12),
        ) { transform() }
    }
    if (options != null) {
        Box(
            Modifier.fillMaxWidth().padding(vertical = HitGap).heightIn(min = Sizes.touchTarget),
            contentAlignment = Alignment.Center,
        ) { options() }
    } else {
        Spacer(Modifier.height(PanelGap))
    }
    tools()
}

/**
 * The panel's tool row: [tools], spread evenly between the screen margins. A narrow phone gets narrower margins first,
 * and a window too narrow for all [count] of them scrolls them.
 */
@Composable
internal fun PanelToolRow(
    count: Int,
    tools: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val items = Sizes.controlLarge * count
        val gaps = count - 1
        val margin = ((maxWidth - items - Spacing.s2 * gaps) / 2).coerceIn(Spacing.s6, Layout.screenMargin)
        // Whole pixels, since gaps rounded up would push the last tool past its margin
        val gap = with(LocalDensity.current) { floor(((maxWidth - margin * 2 - items) / gaps).coerceAtLeast(Spacing.s2).toPx()).toDp() }
        val scroll = rememberScrollState()
        Row(
            modifier =
                Modifier
                    .padding(horizontal = margin)
                    .fillMaxWidth()
                    .height(Sizes.controlLarge)
                    .shadedScroll(scroll, vertical = false),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) { tools() }
    }
}

private val PanelShape = RoundedCornerShape(topStart = Radii.largeIncreased, topEnd = Radii.largeIncreased)
