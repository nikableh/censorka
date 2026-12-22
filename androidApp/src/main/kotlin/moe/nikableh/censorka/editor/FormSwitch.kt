package moe.nikableh.censorka.editor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import moe.nikableh.censorka.theme.Spacing

/**
 * The inside of a chip with two forms, such as Rectangle and Square. [content] draws the icon and name of one form,
 * and with [twoForms] two dots stacked at the end show which form is on, the lower one lit for the [second]. When the
 * form flips, the lit dot slides to its place and the icon and name slide with it over the same 200 ms.
 */
@Composable
fun FormSwitch(
    second: Boolean,
    twoForms: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.(second: Boolean) -> Unit,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s4)) {
        AnimatedContent(
            targetState = second,
            transitionSpec = { formChange(down = targetState) },
            contentAlignment = Alignment.CenterStart,
            label = "form",
        ) { form ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s6)) {
                content(form)
            }
        }
        if (twoForms) FormDots(second)
    }
}

/**
 * The icon and name move with the lit dot: down and out, the new form in from above, for the second form, and up for
 * the first. The chip's width follows over the same 200 ms.
 */
internal fun formChange(down: Boolean): ContentTransform {
    val spec = tween<IntOffset>(FORM_SLIDE_MILLIS, easing = StandardEasing)
    val fade = tween<Float>(FORM_SLIDE_MILLIS, easing = StandardEasing)
    val sign = if (down) 1 else -1
    return ContentTransform(
        targetContentEnter = slideInVertically(spec) { -sign * it / 2 } + fadeIn(fade),
        initialContentExit = slideOutVertically(spec) { sign * it / 2 } + fadeOut(fade),
        sizeTransform = SizeTransform(clip = false) { _, _ -> tween(FORM_SLIDE_MILLIS, easing = StandardEasing) },
    )
}

/** What the dots take at the end of a chip, with the gap before them. */
internal val FormDotsRoom = Spacing.s4 + Spacing.s4

/** Two dots stacked at the end of a chip or of the Brush button. The lit one slides down for the second form. */
@Composable
internal fun FormDots(
    second: Boolean,
    modifier: Modifier = Modifier,
) {
    val lit =
        animateDpAsState(
            targetValue = if (second) Spacing.s4 + Spacing.s2 else Spacing.s0,
            animationSpec = tween(FORM_SLIDE_MILLIS, easing = StandardEasing),
            label = "form dot",
        )
    val colour = LocalContentColor.current
    Box(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
            repeat(2) { Box(Modifier.size(Spacing.s4).background(colour.copy(alpha = DIM_DOT_ALPHA), CircleShape)) }
        }
        Box(Modifier.offset { IntOffset(0, lit.value.roundToPx()) }.size(Spacing.s4).background(colour, CircleShape))
    }
}

/**
 * A swipe up or down on a picked button with two forms does what a second tap does, once per swipe. Either way flips
 * it, since a user who swipes expects the other form and not a direction. Goes before the button's click.
 */
@Composable
internal fun Modifier.formSwipe(
    enabled: Boolean,
    onSwipe: () -> Unit,
): Modifier =
    draggable(
        state = rememberDraggableState {},
        orientation = Orientation.Vertical,
        enabled = enabled,
        onDragStarted = { onSwipe() },
    )

/** Nothing to scroll, so an upright drag is free for [formSwipe]. */
internal val ScrollState.isStill: Boolean get() = maxValue == 0

internal const val FORM_SLIDE_MILLIS = 200

/** The unlit form dot, as the design draws it. The theme has no token for it. */
private const val DIM_DOT_ALPHA = 0.3f
