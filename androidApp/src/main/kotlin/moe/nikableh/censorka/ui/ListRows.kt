package moe.nikableh.censorka.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing

/** Where a row sits in its group, which sets its corners. */
enum class GroupPosition { Single, First, Middle, Last }

/** The corners of a row at this position. Settings rounds group ends by [Radii.largeIncreased], Export by its panels'. */
fun GroupPosition.shape(outer: Dp = Radii.largeIncreased): Shape {
    val inner = Radii.extraSmall
    return when (this) {
        GroupPosition.Single -> RoundedCornerShape(outer)
        GroupPosition.First -> RoundedCornerShape(outer, outer, inner, inner)
        GroupPosition.Middle -> RoundedCornerShape(inner)
        GroupPosition.Last -> RoundedCornerShape(inner, inner, outer, outer)
    }
}

/** Position of item [index] in a group of [count]. */
fun groupPosition(
    index: Int,
    count: Int,
): GroupPosition =
    when {
        count == 1 -> GroupPosition.Single
        index == 0 -> GroupPosition.First
        index == count - 1 -> GroupPosition.Last
        else -> GroupPosition.Middle
    }

@Composable
fun ListSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
        SectionLabel(title, Modifier.padding(bottom = Spacing.s6))
        content()
    }
}

/** The label above a group of rows. */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = Spacing.s16),
    )
}

/**
 * A grouped list row: 56 dp with one line, 72 dp with a second line.
 * [interactionModifier] carries the click or toggle, so the whole row is one target.
 * Export's rows round their group ends by [outerRadius] and lead with a heading in [titleStyle]. A draft's row has its
 * picture in [leading] and its corners in [shape], which change while it is swiped.
 */
@Composable
fun ListRow(
    title: String,
    position: GroupPosition,
    modifier: Modifier = Modifier,
    interactionModifier: Modifier = Modifier,
    supporting: String? = null,
    supportingStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    titleStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    supportingColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    @DrawableRes leadingIcon: Int? = null,
    leadingTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    leading: (@Composable () -> Unit)? = null,
    padding: PaddingValues = PaddingValues(horizontal = Spacing.s16, vertical = Spacing.s8),
    minHeight: Dp = if (supporting == null) Sizes.row else Sizes.rowTwoLine,
    outerRadius: Dp = Radii.largeIncreased,
    shape: Shape = position.shape(outerRadius),
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .then(interactionModifier)
                .padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s16),
    ) {
        leading?.invoke()
        if (leadingIcon != null) {
            Icon(
                painter = painterResource(leadingIcon),
                contentDescription = null,
                tint = leadingTint,
                modifier = Modifier.size(IconSizes.large),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = titleStyle,
                color = titleColor,
            )
            if (supporting != null) {
                Text(
                    text = supporting,
                    style = supportingStyle,
                    color = supportingColor,
                )
            }
        }
        trailing()
    }
}

/** A row that opens a choice, showing the current value and a chevron. */
@Composable
fun ValueRow(
    title: String,
    value: String,
    position: GroupPosition,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    ListRow(
        title = title,
        position = position,
        modifier = modifier,
        interactionModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.atMostHalfWidth(),
        )
        TrailingIcon(R.drawable.ic_chevron_right)
    }
}

/** A refused switch is off, and [supporting] says why. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    position: GroupPosition,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
    outerRadius: Dp = Radii.largeIncreased,
) {
    ListRow(
        title = title,
        position = position,
        modifier = modifier,
        supporting = supporting,
        titleColor = if (enabled) MaterialTheme.colorScheme.onSurface else CensorkaTheme.colors.onSurfaceDisabled,
        outerRadius = outerRadius,
        interactionModifier =
            Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
    ) {
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun TrailingIcon(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    Icon(
        painter = painterResource(icon),
        contentDescription = contentDescription,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(IconSizes.small),
    )
}

/** An arrow that points down while closed and turns up while [open]. */
@Composable
fun ExpandIcon(
    open: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val turn by animateFloatAsState(if (open) HALF_TURN else 0f, label = "arrow")
    Icon(
        painter = painterResource(R.drawable.ic_expand_more),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(IconSizes.small).rotate(turn),
    )
}

private const val HALF_TURN = 180f

// Caps a trailing value at half the width left to it, so a long value cannot squeeze the title into a narrow column.
private fun Modifier.atMostHalfWidth() =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth / 2))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
