package moe.nikableh.censorka.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing

/**
 * The page bar from frames 14 and 44. A [large] title shrinks to titleLarge once content scrolls
 * under the bar, and the bar takes the container colour.
 */
@Composable
fun PageTopBar(
    title: String,
    onBack: () -> Unit,
    scrolled: Boolean,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val container by animateColorAsState(
        targetValue = if (scrolled) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background,
        label = "barContainer",
    )
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(container)
                .windowInsetsPadding(WindowInsets.statusBars)
                .pageWidth(WindowInsets.barsAndCutout)
                .height(Sizes.bar)
                .padding(start = Spacing.s4, end = Spacing.s16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s4),
    ) {
        IconButton(onClick = onBack) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.action_back),
                modifier = Modifier.size(IconSizes.large),
            )
        }
        Text(
            text = title,
            style = if (large && !scrolled) MaterialTheme.typography.headlineMediumEmphasized else MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
    }
}
