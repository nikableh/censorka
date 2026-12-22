package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.AspectLabel
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.label
import moe.nikableh.censorka.domain.geometry.CropGrab
import moe.nikableh.censorka.domain.geometry.CropSide
import moe.nikableh.censorka.domain.geometry.DetentTurn
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageGrab
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.crossesMark
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.EndWrapRow
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.editor.CropState
import moe.nikableh.censorka.ui.sidesBeyond
import kotlin.math.hypot
import kotlin.math.roundToInt
import moe.nikableh.censorka.domain.geometry.Rect as CropRect

/** Callbacks of frame 12 and of the Corners step, frame 12d. */
data class CropActions(
    val onCropClick: () -> Unit = {},
    val onTurnLeftClick: () -> Unit = {},
    val onTurnRightClick: () -> Unit = {},
    val onFlipHorizontalClick: () -> Unit = {},
    val onFlipVerticalClick: () -> Unit = {},
    /** Degrees clockwise. Called while the straighten ruler moves, since nothing is recorded until Apply. */
    val onStraightenChange: (Float) -> Unit = {},
    val onAspectSelect: (AspectPreset) -> Unit = {},
    /** A frame drag ended this far from where it began, in oriented image pixels. Called once per gesture. */
    val onDrag: (CropGrab, Point) -> Unit = { _, _ -> },
    /** The size under the title opens the crop size dialog. */
    val onSizeClick: () -> Unit = {},
    val onSizeType: (CropSide, String) -> Unit = { _, _ -> },
    val onKeepRatioChange: (Boolean) -> Unit = {},
    val onCornersClick: () -> Unit = {},
    /** A drag in the Corners step ended this far from where it began, in photo pixels. Called once per gesture. */
    val onCornersDrag: (PageGrab, Point) -> Unit = { _, _ -> },
    val onCornersDoneClick: () -> Unit = {},
    val onResetClick: () -> Unit = {},
    val onApplyClick: () -> Unit = {},
    val onCancel: () -> Unit = {},
)

/**
 * Frame 12. The image turns, flips and straightens under a crop frame that stays upright, with handles on its corners
 * and sides. [source] is the image with its layers before any transform, so the buttons need no new render. The Corners
 * step, frame 12d, shows the photo with the page's four corners in the same place. In a [wide] window the controls fill
 * the side panel. [view] is the zoom of this session alone, from the fit up. [hapticTick] is the Haptic tick on snap
 * setting, for the straighten ruler.
 */
@Composable
fun CropContent(
    crop: CropState,
    source: CropSource?,
    actions: CropActions,
    hapticTick: Boolean,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    view: CanvasViewState = remember { CanvasViewState(minZoom = 1f) },
) {
    // Both make a new frame, which a zoomed view could leave out of sight
    val actions =
        remember(actions, view) {
            actions.copy(
                onAspectSelect = {
                    view.reset()
                    actions.onAspectSelect(it)
                },
                onResetClick = {
                    view.reset()
                    actions.onResetClick()
                },
            )
        }
    // The session a finger on the frame or a corner would leave, for the canvas and the size in the bar
    var live by remember { mutableStateOf<CropState?>(null) }
    val topBar: @Composable (Modifier) -> Unit = { CropTopBar(crop, { (live ?: crop).outputSize }, actions, it) }
    val canvas: @Composable () -> Unit = {
        CropCanvas(crop, source, view, { live }, { live = it }, actions.onDrag, actions.onCornersDrag)
    }
    if (wide) {
        Row(modifier.fillMaxSize()) {
            Column(
                Modifier
                    .weight(1f)
                    .windowInsetsPadding(WindowInsets.barsAndCutout.only(WindowInsetsSides.Vertical))
                    .windowInsetsPadding(WindowInsets.sidesBeyond(Layout.screenMargin).only(WindowInsetsSides.Left))
                    .padding(top = Spacing.s8),
            ) {
                topBar(Modifier.padding(horizontal = Layout.screenMargin))
                Box(Modifier.weight(1f).fillMaxWidth()) { canvas() }
            }
            SidePanel(contentMargin = Layout.screenMargin) {
                val scroll = rememberScrollState()
                Column(
                    modifier = Modifier.verticalScroll(scroll).padding(bottom = Sizes.bottomInset),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { CropControls(crop, view, actions, hapticTick, wide = true, swipes = scroll.isStill) }
            }
        }
        return
    }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val sides = Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
        topBar(sides.padding(horizontal = Layout.screenMargin))
        Spacer(Modifier.height(Spacing.s8))
        Box(sides.weight(1f).fillMaxWidth()) { canvas() }
        Spacer(Modifier.height(Spacing.s8))
        DockedPanel {
            Spacer(Modifier.height(Spacing.s8))
            CropControls(crop, view, actions, hapticTick)
        }
    }
}

/**
 * Frame 12's bar, with the [size] of the file under the title. The title and the size are one button, which opens the crop
 * size dialog. In the Corners step the size follows from the corners, so there it is only shown. Close then goes back to
 * crop and Done takes the place of Apply. A language too long for one line puts Reset and Apply on a line under the title.
 */
@Composable
private fun CropTopBar(
    crop: CropState,
    size: () -> ImageSize,
    actions: CropActions,
    modifier: Modifier = Modifier,
) {
    val step = crop.placing != null
    val opensSize =
        Modifier.clickable(
            onClickLabel = stringResource(R.string.crop_size_title),
            role = Role.Button,
            onClick = actions.onSizeClick,
        )
    EndWrapRow(
        // Reset's own padding and the title's add to it, and 4 would put the buttons on a second line on a 360 dp phone
        gap = Spacing.s0,
        lineGap = Spacing.s8,
        modifier = modifier.fillMaxWidth(),
        lead = {
            Row(
                modifier = Modifier.heightIn(min = Sizes.controlLarge),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s4),
            ) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
                    EditorIconButton(
                        icon = R.drawable.ic_close,
                        label = stringResource(if (step) R.string.crop_corners_back else R.string.crop_cancel),
                        onClick = actions.onCancel,
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .heightIn(min = Sizes.touchTarget)
                            .clip(CensorkaTheme.extras.chip)
                            .then(if (step) Modifier else opensSize)
                            .padding(start = Spacing.s8, end = Spacing.s4),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(if (step) R.string.crop_corners else R.string.crop_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.semantics { heading() },
                    )
                    Box {
                        // The largest size holds the place, so the buttons never change lines under the finger
                        SizeText(crop.largestSize(), Color.Transparent, Modifier.clearAndSetSemantics {})
                        LiveSizeText(size)
                    }
                }
            }
        },
        trail = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
                TextButton(
                    onClick = actions.onResetClick,
                    modifier = Modifier.height(Sizes.controlLarge),
                    contentPadding = PaddingValues(horizontal = Spacing.s14),
                ) {
                    Text(
                        text = stringResource(R.string.crop_reset),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = if (step) actions.onCornersDoneClick else actions.onApplyClick,
                    modifier = Modifier.height(Sizes.controlLarge),
                    contentPadding = PaddingValues(start = Spacing.s14, end = Spacing.s20),
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(IconSizes.small))
                    Text(
                        text = stringResource(if (step) R.string.action_done else R.string.crop_apply),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(start = Spacing.s8),
                    )
                }
            }
        },
    )
}

/** The most the size in the bar can come to. A flat page's sides may run along the photo's diagonal. */
private fun CropState.largestSize(): ImageSize {
    if (placing == null) return orientedSize
    val diagonal = hypot(orientedSize.width.toFloat(), orientedSize.height.toFloat()).roundToInt()
    return ImageSize(diagonal, diagonal)
}

/** Reads [size] here alone, so a drag redraws the text and not the bar around it. */
@Composable
private fun LiveSizeText(size: () -> ImageSize) = SizeText(size(), MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun SizeText(
    size: ImageSize,
    color: Color,
    modifier: Modifier = Modifier,
) = Text(
    text = stringResource(R.string.crop_size, size.width, size.height),
    style = CensorkaTheme.extras.bodyCompact,
    color = color,
    maxLines = 1,
    modifier = modifier,
)

/**
 * The zoom chip beside the angle, the straighten ruler, the aspect chips and the turn, flip and Corners buttons, in a bar
 * of their own in a [wide] window. The Corners step has the zoom chip and its hint alone.
 */
@Composable
private fun ColumnScope.CropControls(
    crop: CropState,
    view: CanvasViewState,
    actions: CropActions,
    hapticTick: Boolean,
    wide: Boolean = false,
    swipes: Boolean = true,
) {
    val zoomChip: @Composable () -> Unit = { ZoomChip(zoomPercent = view.zoomPercent, rotation = null, onClick = view::reset) }
    if (crop.placing != null) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Layout.screenMargin).padding(bottom = Spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s14),
        ) {
            zoomChip()
            Text(
                text = stringResource(R.string.crop_corners_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val degrees = crop.edit.straightenDegrees
    ZoomRow(
        zoom = zoomChip,
        pill = {
            Text(
                text = stringResource(R.string.crop_angle, degreesText(degrees)),
                style = CensorkaTheme.extras.monoLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        },
        startInset = Spacing.s0,
        modifier = Modifier.padding(horizontal = Layout.screenMargin),
    )
    Spacer(Modifier.height(Spacing.s2))
    StraightenDial(degrees, hapticTick, actions.onStraightenChange)
    Spacer(Modifier.height(Spacing.s12))
    AspectRow(crop.edit.aspect, crop.rect, swipes, actions.onAspectSelect)
    if (wide) {
        Spacer(Modifier.height(Spacing.s14))
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            TurnButtons(crop, actions, Modifier.padding(Spacing.s8))
        }
    } else {
        Spacer(Modifier.height(Spacing.s6))
        ScrollingRow { TurnButtons(crop, actions) }
    }
}

@Composable
private fun TurnButtons(
    crop: CropState,
    actions: CropActions,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.height(Sizes.controlLarge),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s4),
    ) {
        CropToolButton(R.drawable.ic_rotate_left, stringResource(R.string.crop_turn_left), actions.onTurnLeftClick)
        CropToolButton(R.drawable.ic_rotate_right, stringResource(R.string.crop_turn_right), actions.onTurnRightClick)
        CropToolButton(R.drawable.ic_flip_horizontal, stringResource(R.string.crop_flip_horizontal), actions.onFlipHorizontalClick)
        CropToolButton(R.drawable.ic_flip_vertical, stringResource(R.string.crop_flip_vertical), actions.onFlipVerticalClick)
        CropChip(on = crop.edit.corners != null, onClick = actions.onCornersClick, modifier = Modifier.padding(start = Spacing.s4)) {
            Row(
                modifier = Modifier.padding(horizontal = Spacing.s12),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s6),
            ) {
                Icon(painterResource(R.drawable.ic_corners), contentDescription = null, modifier = Modifier.size(IconSizes.xsmall))
                Text(text = stringResource(R.string.crop_corners), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CropToolButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
) = EditorIconButton(icon = icon, label = label, onClick = onClick)

/** "-2.5°" as frame 12 writes it. Whole degrees keep the decimal, so the centred text does not jump as the ruler moves. */
@Composable
private fun degreesText(degrees: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    return String.format(locale, "%.1f", degrees)
}

/**
 * Frame 12's straighten ruler: a minor tick every 10 dp, a major one every 50 and a primary marker at the angle,
 * from -45 at the left to 45 at the right, so a major tick marks every 15 degrees and the middle one 0. Only a drag
 * turns it, by the distance the finger moves, so a tap anywhere changes nothing. A drag sticks at 0 as [DetentTurn]
 * says. It reports steps of a tenth of a degree, and keeps a slider's accessibility actions and arrow keys. With
 * [hapticTick] on, a drag ticks when it lands on 0 or reaches a major tick.
 */
@Composable
private fun StraightenDial(
    degrees: Float,
    hapticTick: Boolean,
    onChange: (Float) -> Unit,
) {
    val label = stringResource(R.string.crop_straighten)
    val minor = MaterialTheme.colorScheme.outline
    val major = MaterialTheme.colorScheme.onSurface
    val marker = MaterialTheme.colorScheme.primary
    val currentDegrees by rememberUpdatedState(degrees)
    val currentOnChange by rememberUpdatedState(onChange)
    val currentHapticTick by rememberUpdatedState(hapticTick)
    val haptics = LocalHapticFeedback.current
    var turn by remember { mutableStateOf(DetentTurn(degrees)) }
    var width by remember { mutableFloatStateOf(1f) }

    fun report(value: Float) {
        val stepped = straightenStep(value)
        if (stepped != currentDegrees) currentOnChange(stepped)
    }
    Canvas(
        modifier =
            Modifier
                .size(width = ComponentSizes.straightenWidth, height = ComponentSizes.straightenHeight)
                .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(degrees, -MAX_STRAIGHTEN..MAX_STRAIGHTEN, STRAIGHTEN_STEPS)
                    setProgress { value ->
                        report(value)
                        true
                    }
                }.onKeyEvent { event ->
                    val step =
                        when (event.key) {
                            Key.DirectionLeft, Key.DirectionDown -> -STRAIGHTEN_STEP
                            Key.DirectionRight, Key.DirectionUp -> STRAIGHTEN_STEP
                            else -> return@onKeyEvent false
                        }
                    if (event.type == KeyEventType.KeyDown) report(currentDegrees + step)
                    true
                }.focusable()
                .draggable(
                    orientation = Orientation.Horizontal,
                    onDragStarted = { turn = DetentTurn(currentDegrees) },
                    state =
                        rememberDraggableState { delta ->
                            val before = straightenStep(turn.shown)
                            val next = turn.turnedBy(delta * 2 * MAX_STRAIGHTEN / width)
                            turn = next.copy(shown = next.shown.coerceIn(-MAX_STRAIGHTEN, MAX_STRAIGHTEN))
                            val after = straightenStep(turn.shown)
                            if (currentHapticTick && crossesMark(before, after, STRAIGHTEN_MARK_DEGREES)) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            report(turn.shown)
                        },
                ),
    ) {
        val step = ComponentSizes.rulerMinorSpacing.toPx()
        val every = (ComponentSizes.rulerMajorSpacing.toPx() / step).roundToInt()
        val count = (size.width / step).roundToInt()
        for (i in 0..count) {
            val big = i % every == 0
            val length = (if (big) ComponentSizes.straightenMajorTick else ComponentSizes.straightenMinorTick).toPx()
            val tick = (if (big) Strokes.regular else Strokes.hairline).toPx()
            drawRect(
                color = if (big) major else minor,
                topLeft = Offset(i * step - tick / 2f, (size.height - length) / 2f),
                size = Size(tick, length),
            )
        }
        val handle = ComponentSizes.sliderHandleWidth.toPx()
        val x = (degrees + MAX_STRAIGHTEN) / (2 * MAX_STRAIGHTEN) * size.width
        drawRoundRect(marker, Offset(x - handle / 2f, 0f), Size(handle, size.height), CornerRadius(handle / 2f))
    }
}

/** [degrees] clamped to the straighten range and rounded to the tenth of a degree steps the ruler reports. */
private fun straightenStep(degrees: Float): Float =
    (degrees.coerceIn(-MAX_STRAIGHTEN, MAX_STRAIGHTEN) * STEPS_PER_DEGREE).roundToInt() / STEPS_PER_DEGREE.toFloat() + 0f

/**
 * The ratio chips. The picked one reads the way [frame] lies, so a second tap on 4:3 or 16:9 shows 3:4 or 9:16. Without
 * [swipes] an upright drag on it is left to the panel's scroll.
 */
@Composable
private fun AspectRow(
    selected: AspectPreset,
    frame: CropRect,
    swipes: Boolean,
    onSelect: (AspectPreset) -> Unit,
) = ScrollingRow {
    AspectPreset.entries.forEach { preset ->
        val on = preset == selected
        AspectChip(preset, preset.label(if (on) frame else null), on, swipes) { onSelect(preset) }
    }
}

/** A centred row that scrolls sideways once a language or a large font makes it wider than the panel. */
@Composable
private fun ScrollingRow(content: @Composable RowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .widthIn(min = maxWidth)
                    .padding(horizontal = Layout.screenMargin),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s4, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
private fun AspectLabel.chipText(): String =
    when (this) {
        AspectLabel.Free -> stringResource(R.string.crop_aspect_free)
        AspectLabel.Original -> stringResource(R.string.crop_aspect_original)
        AspectLabel.Square -> stringResource(R.string.aspect_one_one)
        else -> text()
    }

/** Which way a chip that turns lies, or null for a ratio that has no way. */
private val AspectLabel.portrait: Boolean?
    get() =
        when (this) {
            AspectLabel.FourThree, AspectLabel.SixteenNine -> false
            AspectLabel.ThreeFour, AspectLabel.NineSixteen -> true
            AspectLabel.Free, AspectLabel.Original, AspectLabel.Square -> null
        }

/**
 * A ratio of frame 12. 4:3 and 16:9 lead with the way they lie and end with the form dots of [FormSwitch], the lower one
 * lit for portrait, and the picked one says what a second tap does.
 */
@Composable
private fun AspectChip(
    preset: AspectPreset,
    label: AspectLabel,
    on: Boolean,
    swipes: Boolean,
    onClick: () -> Unit,
) {
    val portrait = label.portrait
    val turnLabel =
        when {
            !on || portrait == null -> null
            portrait -> stringResource(R.string.crop_aspect_to_landscape)
            else -> stringResource(R.string.crop_aspect_to_portrait)
        }
    CropChip(
        on = on,
        onClick = onClick,
        onClickLabel = turnLabel,
        swipes = swipes && on && portrait != null,
    ) {
        FormSwitch(
            second = portrait == true,
            twoForms = portrait != null,
            modifier = Modifier.padding(horizontal = Spacing.s12),
        ) { form ->
            if (portrait != null) {
                Icon(
                    painterResource(if (form) R.drawable.ic_orientation_portrait else R.drawable.ic_orientation_landscape),
                    contentDescription = null,
                    modifier = Modifier.size(IconSizes.xsmall),
                )
            }
            Text(text = preset.label(portrait = form).chipText(), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** `components.chip` in its pressed and plain looks, as frame 12 draws it. With [swipes] a swipe up or down counts as a tap. */
@Composable
private fun CropChip(
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    swipes: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shape = CensorkaTheme.extras.chip
    val border =
        when {
            !on -> MaterialTheme.colorScheme.outlineVariant
            CensorkaTheme.colors.isDark -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.primary
        }
    Surface(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .height(Sizes.control)
                .semantics { selected = on }
                .clip(shape)
                .formSwipe(enabled = swipes, onSwipe = onClick)
                .clickable(onClickLabel = onClickLabel, onClick = onClick),
        shape = shape,
        color = if (on) MaterialTheme.colorScheme.secondaryContainer else CensorkaTheme.colors.floatingSurface,
        contentColor = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(Strokes.hairline, border),
        content = content,
    )
}

private const val MAX_STRAIGHTEN = 45f

private const val STEPS_PER_DEGREE = 10
private const val STRAIGHTEN_STEP = 1f / STEPS_PER_DEGREE

// The degrees between two major ticks: 50 of the ruler's 300 dp over its 90 degrees
private val STRAIGHTEN_MARK_DEGREES =
    2 * MAX_STRAIGHTEN * ComponentSizes.rulerMajorSpacing.value / ComponentSizes.straightenWidth.value

// ProgressBarRangeInfo counts only the steps between the ends, 899 for tenths from -45 to 45
private val STRAIGHTEN_STEPS = (2 * MAX_STRAIGHTEN * STEPS_PER_DEGREE).roundToInt() - 1
