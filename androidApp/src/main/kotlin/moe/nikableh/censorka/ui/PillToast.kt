package moe.nikableh.censorka.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import moe.nikableh.censorka.theme.Spacing

/**
 * A toast in the platform's look, drawn by the screen so it can sit above its buttons instead of over them. It shows
 * [text] each time [shows] goes up, for as long as the platform's short toast, and hides at once when [text] goes. The
 * time starts once the screen is no longer [covered], as by the splash.
 */
@Composable
fun PillToast(
    text: String?,
    shows: Int,
    modifier: Modifier = Modifier,
    covered: Boolean = false,
) {
    var timing by remember { mutableStateOf(false) }
    // Each show restarts the timer, so a tap while the toast is up keeps it up for the full time. A new text alone
    // shows nothing, so a reason that changes or comes back does not pop up untapped
    LaunchedEffect(shows) { timing = shows > 0 }
    LaunchedEffect(shows, timing, covered) {
        if (timing && !covered) {
            delay(TOAST_MILLIS)
            timing = false
        }
    }
    // The last text stays while the toast fades out after the reason has gone
    var last by remember { mutableStateOf(text) }
    if (text != null) last = text
    AnimatedVisibility(visible = timing && text != null, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        // Not a Surface, which takes the touches meant for what is under it, such as a stroke drawn right after an undo
        Text(
            text = last.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.inverseOnSurface,
            modifier =
                Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .background(MaterialTheme.colorScheme.inverseSurface, CircleShape)
                    .padding(horizontal = Spacing.s16, vertical = Spacing.s10),
        )
    }
}

/**
 * A [PillToast] for a field of the screen state. It shows once for each [request] that arrives, and [onShow] then clears
 * the field. A null [text] shows nothing.
 */
@Composable
fun <T : Any> PillToast(
    request: T?,
    text: @Composable (T) -> String?,
    onShow: () -> Unit,
    modifier: Modifier = Modifier,
    covered: Boolean = false,
) {
    var shows by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf<T?>(null) }
    val currentOnShow by rememberUpdatedState(onShow)
    LaunchedEffect(request) {
        if (request != null) {
            shown = request
            shows++
            currentOnShow()
        }
    }
    PillToast(text = shown?.let { text(it) }, shows = shows, modifier = modifier, covered = covered)
}

/** Takes no height from its parent and draws [gap] above the parent's top edge. */
fun Modifier.aboveAnchor(gap: Dp): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(placeable.width, 0) { placeable.place(0, -placeable.height - gap.roundToPx()) }
    }

/** A refused action reads as such to TalkBack, with its reason, while it still takes the tap that shows the reason. */
fun Modifier.refusedBy(reason: String?): Modifier = if (reason == null) this else semantics { stateDescription = reason }

/** As long as the platform's short toast. */
private const val TOAST_MILLIS = 2000L
