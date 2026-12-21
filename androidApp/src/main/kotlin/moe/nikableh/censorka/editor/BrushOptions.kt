package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.text
import kotlin.math.roundToInt

/** What the brush options call. */
data class BrushOptionsActions(
    val onNewLayerClick: () -> Unit = {},
    val onLoupeClick: () -> Unit = {},
    /** The brush size in percent of the image's shorter side. */
    val onSizeChange: (Float) -> Unit = {},
    /** The slider was let go, which keeps the size it left. */
    val onSizeRelease: () -> Unit = {},
    /** The size beside the slider opens the brush size dialog. */
    val onSizeClick: () -> Unit = {},
)

/**
 * The brush's row in the docked panel: the size in image pixels, its slider and the Loupe toggle. [brush] is the eraser
 * while [erasing]. When the current layer takes no strokes, a note says why in their place, with New layer beside it as
 * the way on. The eraser gets the note alone, since a new layer has nothing to erase. [onSizeHold] says whether a finger
 * is on the slider.
 */
@Composable
internal fun BrushPanelOptions(
    brush: Brush,
    imageSize: ImageSize,
    draw: Availability,
    loupe: Boolean,
    actions: BrushOptionsActions,
    onSizeHold: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    erasing: Boolean = false,
    end: (@Composable () -> Unit)? = null,
) {
    val refusal = (draw as? Availability.Unavailable)?.reason?.text()
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = Layout.screenMargin),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.CenterHorizontally),
    ) {
        if (refusal != null) {
            RefusalNote(refusal, raised = false, modifier = Modifier.weight(1f, fill = false))
            if (!erasing) NewLayerChip(actions.onNewLayerClick, raised = false)
        } else {
            BrushSize(brush, imageSize, erasing, actions, onSizeHold, Modifier.weight(1f))
            val label = stringResource(R.string.editor_loupe)
            OptionChip(
                onClick = actions.onLoupeClick,
                on = loupe,
                square = true,
                raised = false,
                modifier =
                    Modifier.semantics {
                        role = Role.Switch
                        toggleableState = ToggleableState(loupe)
                        contentDescription = label
                    },
            ) { Icon(painterResource(R.drawable.ic_loupe), contentDescription = null, modifier = Modifier.size(IconSizes.medium)) }
        }
        end?.invoke()
    }
}

@Composable
private fun BrushSize(
    brush: Brush,
    imageSize: ImageSize,
    erasing: Boolean,
    actions: BrushOptionsActions,
    onHold: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = stringResource(if (erasing) R.string.eraser_size else R.string.brush_size)
    val value = stringResource(R.string.editor_pixels, brush.imageWidth(imageSize).roundToInt())
    // A slider that leaves mid-move, with its tool, still keeps its size
    val release by rememberUpdatedState(actions.onSizeRelease)
    DisposableEffect(Unit) { onDispose { release() } }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        Box(
            modifier =
                Modifier
                    .height(Sizes.touchTarget)
                    .widthIn(min = Sizes.touchTarget)
                    .clip(CensorkaTheme.extras.chip)
                    .clickable(role = Role.Button, onClick = actions.onSizeClick)
                    .semantics { contentDescription = "$name, $value" },
            contentAlignment = Alignment.CenterStart,
        ) {
            // The widest size the image allows holds the place, so the slider does not move under the finger
            Text(
                text = stringResource(R.string.editor_pixels, Brush.imageWidths(imageSize).last),
                style = CensorkaTheme.extras.monoMedium,
                color = Color.Transparent,
                modifier = Modifier.clearAndSetSemantics {},
            )
            Text(text = value, style = CensorkaTheme.extras.monoMedium, modifier = Modifier.clearAndSetSemantics {})
        }
        SheetSlider(
            value = Brush.sizeScale.position(brush.sizePercent),
            onValueChange = {
                val picked = brush.copy(sizePercent = Brush.sizeScale.valueAt(it)).inWholePixels(imageSize)
                actions.onSizeChange(picked.sizePercent)
            },
            label = name,
            onRelease = actions.onSizeRelease,
            modifier = Modifier.weight(1f).semantics { stateDescription = value }.reportsHold(onHold),
        )
    }
}

/** Tells [onHold] while a finger is down, also before it moves the slider. */
@Composable
private fun Modifier.reportsHold(onHold: (Boolean) -> Unit): Modifier {
    val currentOnHold by rememberUpdatedState(onHold)
    DisposableEffect(Unit) { onDispose { currentOnHold(false) } }
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            currentOnHold(true)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
            currentOnHold(false)
        }
    }
}

/**
 * The brush's options row floating over the image in a wide window, with the Loupe toggle and the same note and New layer
 * as [BrushPanelOptions]. The size lives in the Redaction style panel there.
 */
@Composable
fun BrushOptionsRow(
    draw: Availability,
    loupe: Boolean,
    actions: BrushOptionsActions,
    modifier: Modifier = Modifier,
    erasing: Boolean = false,
    end: (@Composable () -> Unit)? = null,
) {
    OptionsRow(modifier, end = end) {
        val refusal = (draw as? Availability.Unavailable)?.reason?.text()
        if (refusal != null) {
            RefusalNote(refusal, raised = true)
            if (!erasing) NewLayerChip(actions.onNewLayerClick, raised = true)
        }
        ToggleChip(R.drawable.ic_loupe, stringResource(R.string.editor_loupe), loupe, actions.onLoupeClick)
    }
}

/** Why a brush stroke would go nowhere, in the inverse colours of a snackbar so it reads as a note, not a control. */
@Composable
private fun RefusalNote(
    text: String,
    raised: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.heightIn(min = Sizes.control).semantics { liveRegion = LiveRegionMode.Polite },
        shape = CensorkaTheme.extras.chip,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = if (raised) level1() else Elevations.none,
    ) {
        Box(Modifier.padding(horizontal = Spacing.s14), contentAlignment = Alignment.Center) {
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Makes a new empty layer above the current one, in the chip's selected look so it reads as the way on. */
@Composable
private fun NewLayerChip(
    onClick: () -> Unit,
    raised: Boolean,
) {
    OptionChip(onClick = onClick, on = true, raised = raised) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(IconSizes.small))
        Text(text = stringResource(R.string.editor_new_layer), style = MaterialTheme.typography.labelLarge)
    }
}

/** An icon and a label that switch a setting, in the chip's selected look while [on]. */
@Composable
private fun ToggleChip(
    @DrawableRes icon: Int,
    label: String,
    on: Boolean,
    onToggle: () -> Unit,
) {
    OptionChip(
        onClick = onToggle,
        on = on,
        modifier =
            Modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(on)
            },
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.small))
        Text(text = label, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * What the options row's place holds while the pointer is picked and no layer is selected. It floats in a wide window,
 * and is plain text in the [docked] panel.
 */
@Composable
fun PointerHint(
    modifier: Modifier = Modifier,
    docked: Boolean = false,
) {
    Surface(
        modifier = modifier.height(Sizes.control).semantics { liveRegion = LiveRegionMode.Polite },
        shape = CircleShape,
        color = if (docked) Color.Transparent else CensorkaTheme.colors.floatingSurface,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = if (docked) Elevations.none else level1(),
    ) {
        Box(Modifier.padding(horizontal = Spacing.s16), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.editor_pointer_hint),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

/**
 * `components.chip`, in its selected look while [on]. A [square] one holds a single icon. Callers give the semantics,
 * and with no [onClick] their own input. A [raised] one floats over the image. A [pill] has the
 * zoom chip's shape and edge, to stand on its line.
 */
@Composable
internal fun OptionChip(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    square: Boolean = false,
    raised: Boolean = true,
    pill: Boolean = false,
    content: @Composable () -> Unit,
) {
    val borderColor =
        when {
            !on -> MaterialTheme.colorScheme.outlineVariant
            CensorkaTheme.colors.isDark -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.primary
        }
    val size =
        modifier
            .minimumInteractiveComponentSize()
            .height(Sizes.control)
            .then(if (square) Modifier.width(Sizes.control) else Modifier)
    val elevation = if (raised) level1() else Elevations.none
    val color = if (on) MaterialTheme.colorScheme.secondaryContainer else CensorkaTheme.colors.floatingSurface
    val contentColor =
        if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
    val shape = if (pill) CircleShape else CensorkaTheme.extras.chip
    val border = if (pill && !on) null else BorderStroke(Strokes.hairline, borderColor)
    val row: @Composable () -> Unit = {
        Row(
            modifier = if (square) Modifier else Modifier.padding(horizontal = Spacing.s14),
            horizontalArrangement = if (square) Arrangement.Center else Arrangement.spacedBy(Spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
    if (onClick != null) {
        Surface(onClick, size, shape = shape, color = color, contentColor = contentColor, border = border, shadowElevation = elevation) {
            row()
        }
    } else {
        Surface(size, shape = shape, color = color, contentColor = contentColor, border = border, shadowElevation = elevation) { row() }
    }
}
