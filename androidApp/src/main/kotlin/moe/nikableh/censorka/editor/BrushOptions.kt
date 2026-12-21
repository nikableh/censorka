package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.text

/** What the brush options row calls. */
data class BrushOptionsActions(
    val onNewLayerClick: () -> Unit = {},
    val onSnapToLayersClick: () -> Unit = {},
    val onLoupeClick: () -> Unit = {},
)

/**
 * The options row above the toolbar for the brush, with the Loupe toggle. When the current layer takes no brush strokes,
 * a note says why and New layer stands beside it, since it is the way on. With the eraser on it is not, since a new layer
 * has nothing to erase, so the note stands alone. [snapToLayers] is null while the ruler is off,
 * since snapping acts only on ruler strokes. The brush size lives in the Redaction style sheet, which the style button
 * opens.
 */
@Composable
fun BrushOptionsRow(
    draw: Availability,
    loupe: Boolean,
    actions: BrushOptionsActions,
    modifier: Modifier = Modifier,
    erasing: Boolean = false,
    snapToLayers: Boolean? = null,
    end: (@Composable () -> Unit)? = null,
) {
    OptionsRow(modifier, end = end) {
        if (snapToLayers !=
            null
        ) {
            ToggleChip(R.drawable.ic_magnet, stringResource(R.string.editor_snap), snapToLayers, actions.onSnapToLayersClick)
        }
        val refusal = (draw as? Availability.Unavailable)?.reason?.text()
        if (refusal != null) {
            RefusalNote(refusal)
            if (!erasing) NewLayerChip(actions.onNewLayerClick)
        }
        ToggleChip(R.drawable.ic_loupe, stringResource(R.string.editor_loupe), loupe, actions.onLoupeClick)
    }
}

/** Why a brush stroke would go nowhere, in the inverse colours of a snackbar so it reads as a note, not a control. */
@Composable
private fun RefusalNote(text: String) {
    Surface(
        modifier = Modifier.height(Sizes.control).semantics { liveRegion = LiveRegionMode.Polite },
        shape = CensorkaTheme.extras.chip,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = level1(),
    ) {
        Box(Modifier.padding(horizontal = Spacing.s14), contentAlignment = Alignment.Center) {
            Text(text = text, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    }
}

/** Makes a new empty layer above the current one, in the chip's selected look so it reads as the way on. */
@Composable
private fun NewLayerChip(onClick: () -> Unit) {
    OptionChip(onClick = onClick, on = true) {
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

/** What the options row's place holds while the pointer is picked and no layer is selected. */
@Composable
fun PointerHint(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.height(Sizes.control).semantics { liveRegion = LiveRegionMode.Polite },
        shape = CircleShape,
        color = CensorkaTheme.colors.floatingSurface,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = level1(),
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
 * and with no [onClick] their own input.
 */
@Composable
internal fun OptionChip(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    square: Boolean = false,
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
    val shape = CensorkaTheme.extras.chip
    val color = if (on) MaterialTheme.colorScheme.secondaryContainer else CensorkaTheme.colors.floatingSurface
    val contentColor =
        if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
    val border = BorderStroke(Strokes.hairline, borderColor)
    val row: @Composable () -> Unit = {
        Row(
            modifier = if (square) Modifier else Modifier.padding(horizontal = Spacing.s14),
            horizontalArrangement = if (square) Arrangement.Center else Arrangement.spacedBy(Spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
    if (onClick != null) {
        Surface(onClick, size, shape = shape, color = color, contentColor = contentColor, border = border, shadowElevation = level1()) {
            row()
        }
    } else {
        Surface(size, shape = shape, color = color, contentColor = contentColor, border = border, shadowElevation = level1()) { row() }
    }
}
