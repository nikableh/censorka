package moe.nikableh.censorka.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import moe.nikableh.censorka.theme.Spacing

/**
 * `components.dockedBar`, a page's buttons in a place of their own below what scrolls. It looks like the page until
 * something is [scrolledUnder] it. The fill reaches the window's sides and lies under the navigation bar, while the
 * buttons stay in the page's width.
 */
@Composable
fun DockedBar(
    scrolledUnder: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .background(dockedFill(scrolledUnder))
                .windowInsetsPadding(WindowInsets.pageBottom)
                .pageWidth(WindowInsets.barsAndCutout)
                .padding(top = Spacing.s12),
        contentAlignment = Alignment.TopCenter,
        content = content,
    )
}

/** The fill of a docked bar, which Export's header takes too. */
@Composable
fun dockedFill(scrolledUnder: Boolean): Color {
    val fill by animateColorAsState(
        targetValue = if (scrolledUnder) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background,
        label = "dockedFill",
    )
    return fill
}

/** Whether content goes on below. A scroll that was not laid out yet says it does, which would flash the fill on a page that fits. */
val ScrollState.goesOnBelow: Boolean get() = canScrollForward && maxValue != Int.MAX_VALUE
