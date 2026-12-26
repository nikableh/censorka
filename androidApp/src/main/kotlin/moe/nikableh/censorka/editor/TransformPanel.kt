package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.geometry.TransformControl
import moe.nikableh.censorka.domain.geometry.TransformTab
import moe.nikableh.censorka.domain.geometry.changeOf
import moe.nikableh.censorka.domain.geometry.clockwiseTurn
import moe.nikableh.censorka.domain.geometry.crossesMark
import moe.nikableh.censorka.domain.geometry.halfTurnRange
import moe.nikableh.censorka.domain.geometry.ownBox
import moe.nikableh.censorka.domain.geometry.reachable
import moe.nikableh.censorka.domain.geometry.shownBounds
import moe.nikableh.censorka.domain.geometry.showsOnImage
import moe.nikableh.censorka.domain.geometry.stepped
import moe.nikableh.censorka.domain.geometry.transformed
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.LayerSelection
import moe.nikableh.censorka.ui.editor.TransformMenu
import moe.nikableh.censorka.ui.text
import kotlin.math.abs
import kotlin.math.roundToInt

/** Callbacks of the transform menu, frame 19. What its dials do goes through [SelectionActions.onLayerTransform]. */
data class TransformActions(
    /** Opens or closes the menu. */
    val onClick: () -> Unit = {},
    val onTabSelect: (TransformTab) -> Unit = {},
    val onLockToggle: (TransformControl) -> Unit = {},
    /** Links the layer's width and height, or lets each change on its own. */
    val onLinkToggle: () -> Unit = {},
    /** A key took the tab's value this many steps up, or down when negative. */
    val onStep: (TransformTab, steps: Int) -> Unit = { _, _ -> },
    val onResetClick: () -> Unit = {},
)

/** Frame 19 as a card over a wide window's options row, `components.panel`. */
@Composable
internal fun TransformCard(
    state: EditorUiState.Ready,
    selection: LayerSelection,
    editState: CanvasEditState,
    actions: EditorActions,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CensorkaTheme.extras.panel,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = Elevations.level4,
        border = if (CensorkaTheme.colors.isDark) null else BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        TransformControls(state, selection, editState, actions, Modifier.padding(horizontal = Spacing.s14, vertical = Spacing.s12))
    }
}

/**
 * Frame 19: Reset, a tab with its value for each of X, Y, Size and Angle, and the picked one's lock, keys and dial. The
 * size has a chain too, which splits its tab into W and H. The values follow whatever changes the layer on the image.
 */
@Composable
internal fun TransformControls(
    state: EditorUiState.Ready,
    selection: LayerSelection,
    editState: CanvasEditState,
    actions: EditorActions,
    modifier: Modifier = Modifier,
) {
    val menu = selection.transform ?: return
    val document = state.document
    val shape = editState.shapeOf(selection.id, document) ?: return
    val values = TransformValues.of(shape, menu.degrees + clockwiseTurn(editState.turnedPast(document), document.transform), document)
    val transform = actions.layers.transform
    val tab = menu.tab

    fun step(steps: Int) {
        editState.keySteps++
        transform.onStep(tab, steps)
    }
    Column(modifier) {
        TitleLine(menu.reset, transform.onResetClick)
        TabRow(menu.tabs, Modifier.padding(top = Spacing.s8).selectableGroup()) {
            menu.tabs.forEachIndexed { i, shown ->
                ValueTab(
                    label = stringResource(shown.label),
                    value = values.text(shown),
                    selected = shown == tab,
                    first = i == 0,
                    last = i == menu.tabs.lastIndex,
                    onClick = { transform.onTabSelect(shown) },
                )
            }
        }
        Row(
            modifier = Modifier.padding(top = Spacing.s12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s4),
        ) {
            LockButton(tab.control, locked = tab.control in selection.locks, onToggle = { transform.onLockToggle(tab.control) })
            if (tab.control == TransformControl.Size) LinkButton(selection.linked, transform.onLinkToggle)
            val (less, more) = tab.keys()
            StepKey(less, menu.less) { step(-it) }
            // A dial starts afresh on another tab or layer, which drops a drag that was under way
            Box(Modifier.weight(1f)) {
                key(tab, selection.id) {
                    TransformDial(
                        tab = tab,
                        value = values.of(tab),
                        valueText = values.text(tab),
                        availability = selection.edit,
                        hapticTick = state.hapticTickOnSnap,
                        editState = editState,
                        onStart = { from -> startDrag(tab, from, selection, document, editState, actions) },
                    )
                }
            }
            StepKey(more, menu.more) { step(it) }
        }
    }
}

@Composable
private fun TitleLine(
    reset: Availability,
    onReset: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(Sizes.control), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.layer_transform),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        val reason = (reset as? Availability.Unavailable)?.reason?.text()
        // The text, not the button's edge, ends on the panel's margin
        ReasonTooltip(reason, Modifier.offset(x = Spacing.s12)) { showReason ->
            TextButton(
                onClick = if (reason == null) onReset else showReason,
                modifier =
                    Modifier.height(Sizes.control).semantics { if (reason != null) stateDescription = reason },
                colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = if (reason == null) MaterialTheme.colorScheme.primary else CensorkaTheme.colors.onSurfaceDisabled,
                    ),
                contentPadding = PaddingValues(horizontal = Spacing.s12),
            ) { Text(text = stringResource(R.string.action_reset), style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1) }
        }
    }
}

/**
 * One place for each of [tabs], the Size tab [SIZE_TAB_WEIGHT] times as wide as the others. Where that cuts a value short,
 * as in a small wide window, each tab gets the width of its text and an equal part of what is left.
 */
@Composable
private fun TabRow(
    tabs: List<TransformTab>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gap = Spacing.s2.roundToPx()
        val free = constraints.maxWidth - gap * (measurables.size - 1)
        val weights = tabs.map { if (it == TransformTab.Size) SIZE_TAB_WEIGHT else 1f }
        val shares = weights.map { free * it / weights.sum() }
        val texts = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
        val left = (free - texts.sum()).toFloat() / texts.size
        val widths = if (shares.zip(texts).all { (share, text) -> share >= text }) shares else texts.map { it + left }
        val ends = widths.runningReduce(Float::plus).map { it.roundToInt() }
        val starts = listOf(0) + ends.dropLast(1)
        val placed =
            measurables.mapIndexed { i, tab -> tab.measure(Constraints.fixedWidth((ends[i] - starts[i]).coerceAtLeast(0))) }
        layout(constraints.maxWidth, placed.maxOf { it.height }) {
            placed.forEachIndexed { i, tab -> tab.placeRelative(starts[i] + gap * i, 0) }
        }
    }
}

@Composable
private fun ValueTab(
    label: String,
    value: String,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val end = Sizes.controlLarge / 2
    val left = if (first) end else Radii.small
    val right = if (last) end else Radii.small
    Column(
        modifier =
            Modifier
                .height(Sizes.controlLarge)
                .clip(RoundedCornerShape(topStart = left, bottomStart = left, topEnd = right, bottomEnd = right))
                .background(if (selected) colours.primary else colours.surfaceContainerHighest)
                .clickable(role = Role.Tab, onClick = onClick)
                .semantics { this.selected = selected }
                .padding(horizontal = Spacing.s4),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colours.onPrimary else colours.onSurface,
            maxLines = 1,
        )
        Text(
            text = value,
            style = CensorkaTheme.extras.monoSmall,
            color = if (selected) colours.onPrimary else colours.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** Keeps fingers on the image from changing [control]. */
@Composable
private fun LockButton(
    control: TransformControl,
    locked: Boolean,
    onToggle: () -> Unit,
) {
    SquareToggle(
        on = locked,
        icon = if (locked) R.drawable.ic_lock else R.drawable.ic_lock_open,
        label = stringResource(R.string.transform_lock, stringResource(control.label)),
        onToggle = onToggle,
    )
}

/** Keeps the layer's proportions while it is on. */
@Composable
private fun LinkButton(
    linked: Boolean,
    onToggle: () -> Unit,
) {
    SquareToggle(
        on = linked,
        icon = if (linked) R.drawable.ic_link else R.drawable.ic_link_off,
        label = stringResource(R.string.crop_size_keep_ratio),
        onToggle = onToggle,
    )
}

@Composable
private fun SquareToggle(
    on: Boolean,
    @DrawableRes icon: Int,
    label: String,
    onToggle: () -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val border =
        when {
            !on -> colours.outlineVariant
            CensorkaTheme.colors.isDark -> colours.secondaryContainer
            else -> colours.primary
        }
    Box(
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .size(Sizes.control)
                .clip(CensorkaTheme.extras.chip)
                .background(if (on) colours.secondaryContainer else colours.surfaceContainer)
                .border(Strokes.hairline, border, CensorkaTheme.extras.chip)
                .toggleable(value = on, role = Role.Switch, onValueChange = { onToggle() })
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = if (on) colours.onSecondaryContainer else colours.onSurface,
            modifier = Modifier.size(IconSizes.medium),
        )
    }
}

/** A 48 by 44 key. A tap makes one step and a long press [TransformMenu.HELD_STEPS]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StepKey(
    face: KeyFace,
    availability: Availability,
    onStep: (Int) -> Unit,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    val description = stringResource(face.label)
    ReasonTooltip(reason) { showReason ->
        Box(
            modifier =
                Modifier
                    .minimumInteractiveComponentSize()
                    .size(width = Sizes.controlLarge, height = Sizes.control)
                    .clip(CensorkaTheme.extras.chip)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = { if (reason == null) onStep(1) else showReason() },
                        onLongClick = { if (reason == null) onStep(TransformMenu.HELD_STEPS) else showReason() },
                    ).semantics {
                        contentDescription = description
                        if (reason != null) stateDescription = reason
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(face.icon),
                contentDescription = null,
                tint = if (reason == null) MaterialTheme.colorScheme.onSurface else CensorkaTheme.colors.onSurfaceDisabled,
                modifier = Modifier.size(IconSizes.medium),
            )
        }
    }
}

/**
 * A dial with no ends: the ticks run under a marker that stays in the middle, and a drag to the right raises the value, a
 * pixel or 0.3 degrees per dp. One drag is one undo step. With [hapticTick] on it ticks at each major mark. The keys beside
 * it do the same for those who cannot drag.
 */
@Composable
private fun TransformDial(
    tab: TransformTab,
    value: Float,
    valueText: String,
    availability: Availability,
    hapticTick: Boolean,
    editState: CanvasEditState,
    onStart: (from: Float) -> DialDrag?,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    val label = stringResource(tab.dialLabel)
    val colours = MaterialTheme.colorScheme
    val disabled = CensorkaTheme.colors.onSurfaceDisabled
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val decay = rememberSplineBasedDecay<Float>()
    val currentValue by rememberUpdatedState(value)
    val currentHapticTick by rememberUpdatedState(hapticTick)
    var drag by remember { mutableStateOf<DialDrag?>(null) }

    fun end() {
        editState.onCoastLand = null
        drag?.end()
        drag = null
    }

    fun coast(
        turned: DialDrag,
        velocity: Float,
    ) {
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                // With the system's animations off a coast would jump to its end
                if (coroutineContext[MotionDurationScale]?.scaleFactor != 0f) {
                    var at = 0f
                    AnimationState(0f, velocity).animateDecay(decay) {
                        val before = turned.value
                        val position = this.value
                        if (!turned.coastBy((position - at) / density * tab.perDp)) cancelAnimation()
                        at = position
                        if (currentHapticTick && crossesMark(before, turned.value, MARK_DP * tab.perDp)) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                    }
                }
                end()
            }
        editState.onCoastLand = {
            job.cancel()
            end()
        }
        job.start()
    }
    // The menu can close under the finger, and what it dragged was never let go of. What coasts was
    DisposableEffect(Unit) { onDispose { if (editState.onCoastLand != null) editState.landCoast() else drag?.cancel() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { editState.landCoast() }
    ReasonTooltip(reason) { showReason ->
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(Sizes.control)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .semantics {
                    contentDescription = label
                    stateDescription = reason ?: valueText
                }.draggable(
                    orientation = Orientation.Horizontal,
                    onDragStarted = { if (reason == null) drag = onStart(currentValue) else showReason() },
                    onDragStopped = { velocity ->
                        val turned = drag
                        if (turned != null && abs(velocity) >= COAST_FROM_DP * density) coast(turned, velocity) else end()
                    },
                    state =
                        rememberDraggableState { delta ->
                            val dragged = drag ?: return@rememberDraggableState
                            val before = dragged.value
                            dragged.by(delta / density * tab.perDp)
                            if (currentHapticTick && crossesMark(before, dragged.value, MARK_DP * tab.perDp)) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        },
                ),
        ) {
            drawDialTicks(
                zero = center.x + value / tab.perDp * density,
                minor = if (reason == null) colours.outline else disabled,
                major = if (reason == null) colours.onSurface else disabled,
            )
            drawRect(FadedEnds, blendMode = BlendMode.DstIn)
            val height = ComponentSizes.straightenHeight.toPx()
            drawDialMarker(center.x, if (reason == null) colours.primary else disabled, height)
        }
    }
}

/** A drag of [tab]'s dial from the value [from], which changes the layer through [edit]. */
private class DialDrag(
    private val tab: TransformTab,
    private val from: Float,
    private val document: Document,
    private val edit: TransformEdit,
) {
    private var dragged = 0f

    val value: Float get() = from + tab.stepped(from, dragged)

    fun by(units: Float) {
        dragged = edit.start.reachable(tab, dragged + units, document.imageSize, document.transform)
        edit.show(edit.start.changeOf(tab, tab.stepped(from, dragged), document.imageSize, document.transform))
    }

    /** Goes on as [by] does after the finger let go. False where it stops, before the layer leaves the image or at its least size. */
    fun coastBy(units: Float): Boolean {
        val next = edit.start.reachable(tab, dragged + units, document.imageSize, document.transform)
        val change = edit.start.changeOf(tab, tab.stepped(from, next), document.imageSize, document.transform)
        val held = units != 0f && next == dragged
        if (held || !edit.start.transformed(change).showsOnImage(document.imageSize, document.transform)) return false
        dragged = next
        edit.show(change)
        return true
    }

    fun end() = edit.end()

    fun cancel() = edit.cancel()
}

private fun startDrag(
    tab: TransformTab,
    from: Float,
    selection: LayerSelection,
    document: Document,
    editState: CanvasEditState,
    actions: EditorActions,
): DialDrag? {
    val shape = document.layer(selection.id)?.shape ?: return null
    // The dial has its own touch slop
    editState.carried = true
    return DialDrag(tab, from, document, TransformEdit(document, selection.id, shape, editState, actions.selection.onLayerTransform))
}

/** What the tabs show: where the layer's box starts in the image as shown, its own size, and its angle on screen. */
private data class TransformValues(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val degrees: Float,
) {
    fun of(tab: TransformTab): Float =
        when (tab) {
            TransformTab.X -> x
            TransformTab.Y -> y
            TransformTab.Size, TransformTab.Width -> width
            TransformTab.Height -> height
            TransformTab.Angle -> degrees
        }

    @Composable
    fun text(tab: TransformTab): String =
        when (tab) {
            TransformTab.Size -> stringResource(R.string.size_in_pixels, width.roundToInt(), height.roundToInt())
            TransformTab.Angle -> stringResource(R.string.transform_angle_value, tenths(degrees))
            else -> "${of(tab).roundToInt()}"
        }.replace('-', MINUS)

    companion object {
        fun of(
            shape: LayerShape,
            degrees: Float,
            document: Document,
        ): TransformValues {
            val shown = shape.shownBounds(document.imageSize, document.transform)
            val own = shape.ownBox(document.imageSize, document.transform)
            return TransformValues(
                x = shown?.left ?: 0f,
                y = shown?.top ?: 0f,
                width = own?.width ?: 0f,
                height = own?.height ?: 0f,
                degrees = halfTurnRange(degrees),
            )
        }
    }
}

/** One decimal in the language's own form. Adding 0 turns the "-0.0" a tiny angle rounds to into 0. */
@Composable
private fun tenths(degrees: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    return String.format(locale, "%.1f", (degrees * 10).roundToInt() / 10f + 0f)
}

private data class KeyFace(
    @param:DrawableRes val icon: Int,
    @param:StringRes val label: Int,
)

/** The key that lowers the value and the one that raises it. */
private fun TransformTab.keys(): Pair<KeyFace, KeyFace> =
    when (this) {
        TransformTab.X -> {
            KeyFace(R.drawable.ic_nudge_left, R.string.transform_left) to KeyFace(R.drawable.ic_nudge_right, R.string.transform_right)
        }

        TransformTab.Y -> {
            KeyFace(R.drawable.ic_nudge_up, R.string.transform_up) to KeyFace(R.drawable.ic_nudge_down, R.string.transform_down)
        }

        TransformTab.Size -> {
            KeyFace(R.drawable.ic_remove, R.string.transform_shrink) to KeyFace(R.drawable.ic_add, R.string.transform_grow)
        }

        TransformTab.Width -> {
            KeyFace(R.drawable.ic_remove, R.string.transform_narrower) to KeyFace(R.drawable.ic_add, R.string.transform_wider)
        }

        TransformTab.Height -> {
            KeyFace(R.drawable.ic_remove, R.string.transform_shorter) to KeyFace(R.drawable.ic_add, R.string.transform_taller)
        }

        TransformTab.Angle -> {
            KeyFace(R.drawable.ic_rotate_left, R.string.transform_turn_left) to
                KeyFace(R.drawable.ic_rotate_right, R.string.transform_turn_right)
        }
    }

@get:StringRes
private val TransformControl.label: Int
    get() =
        when (this) {
            TransformControl.X -> R.string.transform_x
            TransformControl.Y -> R.string.transform_y
            TransformControl.Size -> R.string.transform_size
            TransformControl.Angle -> R.string.transform_angle
        }

@get:StringRes
private val TransformTab.label: Int
    get() =
        when (this) {
            TransformTab.Width -> R.string.transform_width
            TransformTab.Height -> R.string.transform_height
            else -> control.label
        }

@get:StringRes
private val TransformTab.dialLabel: Int
    get() =
        when (this) {
            TransformTab.X -> R.string.transform_move_x
            TransformTab.Y -> R.string.transform_move_y
            TransformTab.Width -> R.string.crop_size_width
            TransformTab.Height -> R.string.crop_size_height
            TransformTab.Size, TransformTab.Angle -> label
        }

/** How far the value goes per dp of the dial. */
private val TransformTab.perDp: Float get() = if (this == TransformTab.Angle) 0.3f else 1f

/** The speed, in dp a second, from which a dial let go of coasts. Slower than this it stays where the finger left it. */
private const val COAST_FROM_DP = 200f

/** Between the dial's major ticks. */
private val MARK_DP = ComponentSizes.rulerMajorSpacing.value

/** The ticks run out of sight at both ends, since the dial has none. */
private val FadedEnds =
    Brush.horizontalGradient(0f to Color.Transparent, 0.18f to Color.Black, 0.82f to Color.Black, 1f to Color.Transparent)

/** Room for two numbers. */
private const val SIZE_TAB_WEIGHT = 1.35f

private const val MINUS = '−'
