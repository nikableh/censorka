package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.StylePick
import moe.nikableh.censorka.ui.text

/**
 * Frame 34's strip in place of the toolbar while the image waits for a pick. For a strength the line under the title
 * says why the last tap took none. [docked] is without its card, for the panel.
 */
@Composable
fun PickStrip(
    pick: StylePick,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    docked: Boolean = false,
) {
    StripCard(docked, modifier) {
        when (pick) {
            StylePick.Colour -> {
                StripLine(
                    icon = R.drawable.ic_colorize,
                    title = stringResource(R.string.eyedropper_title),
                    text = stringResource(R.string.eyedropper_hint),
                    onCancel = onCancel,
                )
            }

            is StylePick.Strength -> {
                val reason = (pick.lastTap as? Availability.Unavailable)?.reason
                StripLine(
                    icon = R.drawable.ic_colorize,
                    title = stringResource(R.string.strength_pick_title),
                    text = reason?.text() ?: stringResource(R.string.strength_pick_hint),
                    onCancel = onCancel,
                    failed = reason != null,
                )
            }
        }
    }
}

/**
 * Frame 38's strip above the options row while match angle waits. The line under the title says what to do, the angle
 * a lift would set, or why the last lift set nothing. [docked] takes the options row's place in the panel instead.
 */
@Composable
fun MatchAngleStrip(
    liveAngle: Int?,
    lift: Availability,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    docked: Boolean = false,
) {
    val reason = (lift as? Availability.Unavailable)?.reason
    StripCard(docked, modifier) {
        StripLine(
            icon = R.drawable.ic_match_angle,
            title = stringResource(R.string.match_angle),
            text =
                when {
                    liveAngle != null -> stringResource(R.string.match_angle_lift, liveAngle)
                    reason != null -> reason.text()
                    else -> stringResource(R.string.match_angle_hint)
                },
            onCancel = onCancel,
            failed = liveAngle == null && reason != null,
        )
    }
}

/** `components.strip` without its content, or the bare content when [docked]. */
@Composable
private fun StripCard(
    docked: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (docked) {
        Box(modifier) { content() }
        return
    }
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(min = Sizes.bar),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = Elevations.level4,
        border = if (CensorkaTheme.colors.isDark) null else BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}

/** What a strip says and its Cancel. A line that wraps in a long language makes it taller. */
@Composable
private fun StripLine(
    @DrawableRes icon: Int,
    title: String,
    text: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    failed: Boolean = false,
) {
    Row(
        modifier = modifier.heightIn(min = Sizes.bar).padding(start = Spacing.s20, end = Spacing.s8, top = Spacing.s8, bottom = Spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(IconSizes.medium),
        )
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = onCancel,
            modifier = Modifier.height(Sizes.control),
            contentPadding = PaddingValues(horizontal = Spacing.s12),
        ) {
            Text(
                text = stringResource(R.string.action_cancel),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
