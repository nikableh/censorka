package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.AspectLabel
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.label
import moe.nikableh.censorka.domain.geometry.DetentTurn
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.crossesMark
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.OverlayColors
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.EndWrapRow
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.editor.CropState
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Rect as ScreenRect
import moe.nikableh.censorka.domain.geometry.Rect as CropRect

/** Callbacks of frame 12. */
data class CropActions(
    val onCropClick: () -> Unit = {},
    val onTurnLeftClick: () -> Unit = {},
    val onTurnRightClick: () -> Unit = {},
    val onFlipHorizontalClick: () -> Unit = {},
    val onFlipVerticalClick: () -> Unit = {},
    /** Degrees clockwise. Called while the straighten ruler moves, since nothing is recorded until Apply. */
    val onStraightenChange: (Float) -> Unit = {},
    val onAspectSelect: (AspectPreset) -> Unit = {},
    /** A frame drag ended on this rect in oriented image pixels. Called once per gesture. */
    val onRectChange: (CropRect) -> Unit = {},
    val onResetClick: () -> Unit = {},
    val onApplyClick: () -> Unit = {},
    val onCancel: () -> Unit = {},
)

/**
 * Frame 12. The image turns, flips and straightens under a crop frame that stays upright, with handles on its corners
 * and sides. [source] is the image with its layers before any transform, so the buttons need no new render. In a [wide]
 * window the controls fill the side panel. [hapticTick] is the Haptic tick on snap setting, for the straighten ruler.
 */
@Composable
fun CropContent(
    crop: CropState,
    imageSize: ImageSize,
    source: ImageBitmap?,
    actions: CropActions,
    hapticTick: Boolean,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
) {
    if (wide) {
        Row(modifier.fillMaxSize()) {
            Column(
                Modifier
                    .weight(1f)
                    .windowInsetsPadding(WindowInsets.barsAndCutout.only(WindowInsetsSides.Vertical + WindowInsetsSides.Left))
                    .padding(top = Spacing.s8),
            ) {
                CropTopBar(actions, Modifier.padding(horizontal = Layout.screenMargin))
                Box(Modifier.weight(1f).fillMaxWidth()) { CropCanvas(crop, imageSize, source, actions.onRectChange) }
            }
            SidePanel {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = Sizes.bottomInset),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { CropControls(crop, actions, hapticTick) }
            }
        }
        return
    }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(
                        WindowInsets.navigationBars
                            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                            .union(WindowInsets(bottom = Sizes.bottomInset)),
                    ),
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CropTopBar(actions, Modifier.padding(horizontal = Layout.screenMargin))
        Spacer(Modifier.height(Spacing.s8))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CropCanvas(crop, imageSize, source, actions.onRectChange)
        }
        Spacer(Modifier.height(Spacing.s8))
        CropControls(crop, actions, hapticTick)
    }
}

/** Frame 12's bar. A language too long for one line puts Reset and Apply on a line under the title. */
@Composable
private fun CropTopBar(
    actions: CropActions,
    modifier: Modifier = Modifier,
) {
    EndWrapRow(
        gap = Spacing.s8,
        lineGap = Spacing.s8,
        modifier = modifier.fillMaxWidth(),
        lead = {
            Row(
                modifier = Modifier.height(Sizes.controlLarge),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
            ) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
                    EditorIconButton(icon = R.drawable.ic_close, label = stringResource(R.string.crop_cancel), onClick = actions.onCancel)
                }
                Text(
                    text = stringResource(R.string.crop_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(start = Spacing.s4).semantics { heading() },
                )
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
                    onClick = actions.onApplyClick,
                    modifier = Modifier.height(Sizes.controlLarge),
                    contentPadding = PaddingValues(start = Spacing.s14, end = Spacing.s20),
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(IconSizes.small))
                    Text(
                        text = stringResource(R.string.crop_apply),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(start = Spacing.s8),
                    )
                }
            }
        },
    )
}

/** The angle, the straighten ruler, the aspect chips and the turn and flip toolbar under the image. */
@Composable
private fun ColumnScope.CropControls(
    crop: CropState,
    actions: CropActions,
    hapticTick: Boolean,
) {
    val degrees = crop.edit.straightenDegrees
    Text(
        text = stringResource(R.string.crop_angle, degreesText(degrees)),
        style = CensorkaTheme.extras.monoLarge,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(Spacing.s2))
    StraightenDial(degrees, hapticTick, actions.onStraightenChange)
    Spacer(Modifier.height(Spacing.s12))
    AspectRow(crop.edit.aspect, crop.rect, actions.onAspectSelect)
    Spacer(Modifier.height(Spacing.s14))
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            modifier = Modifier.height(Sizes.bar).padding(Spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s4),
        ) {
            CropToolButton(R.drawable.ic_rotate_left, stringResource(R.string.crop_turn_left), actions.onTurnLeftClick)
            CropToolButton(R.drawable.ic_rotate_right, stringResource(R.string.crop_turn_right), actions.onTurnRightClick)
            CropToolButton(R.drawable.ic_flip_horizontal, stringResource(R.string.crop_flip_horizontal), actions.onFlipHorizontalClick)
            CropToolButton(R.drawable.ic_flip_vertical, stringResource(R.string.crop_flip_vertical), actions.onFlipVerticalClick)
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

/** The ratio chips. The picked one reads the way [frame] lies, so a second tap on 4:3 or 16:9 shows 3:4 or 9:16. */
@Composable
private fun AspectRow(
    selected: AspectPreset,
    frame: CropRect,
    onSelect: (AspectPreset) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .widthIn(min = maxWidth)
                    .padding(horizontal = Layout.screenMargin),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s4, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AspectPreset.entries.forEach { preset ->
                val on = preset == selected
                AspectChip(preset, preset.label(if (on) frame else null), on) { onSelect(preset) }
            }
        }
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
 * `components.chip` in its pressed and plain looks, as frame 12 draws the ratios. 4:3 and 16:9 lead with the way they
 * lie and end with the form dots of [FormSwitch], the lower one lit for portrait, and the picked one says what a
 * second tap does.
 */
@Composable
private fun AspectChip(
    preset: AspectPreset,
    label: AspectLabel,
    on: Boolean,
    onClick: () -> Unit,
) {
    val portrait = label.portrait
    val turnLabel =
        when {
            !on || portrait == null -> null
            portrait -> stringResource(R.string.crop_aspect_to_landscape)
            else -> stringResource(R.string.crop_aspect_to_portrait)
        }
    val shape = CensorkaTheme.extras.chip
    val border =
        when {
            !on -> MaterialTheme.colorScheme.outlineVariant
            CensorkaTheme.colors.isDark -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.primary
        }
    Surface(
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .height(Sizes.control)
                .semantics { selected = on }
                .clip(shape)
                .clickable(onClickLabel = turnLabel, onClick = onClick),
        shape = shape,
        color = if (on) MaterialTheme.colorScheme.secondaryContainer else CensorkaTheme.colors.floatingSurface,
        contentColor = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(Strokes.hairline, border),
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

/** Which part of the crop frame a finger holds. */
internal enum class CropGrab(
    val left: Boolean = false,
    val top: Boolean = false,
    val right: Boolean = false,
    val bottom: Boolean = false,
) {
    TopLeft(left = true, top = true),
    TopRight(right = true, top = true),
    BottomLeft(left = true, bottom = true),
    BottomRight(right = true, bottom = true),
    Left(left = true),
    Top(top = true),
    Right(right = true),
    Bottom(bottom = true),
    Move,
}

/**
 * Where the oriented image sits in the crop canvas: fitted inside [area] and centred. [scale] is canvas pixels per
 * oriented image pixel.
 */
internal data class CropFit(
    val origin: Offset,
    val scale: Float,
) {
    fun toScreen(point: Offset): Offset = origin + point * scale

    fun toScreen(rect: CropRect): ScreenRect = ScreenRect(toScreen(Offset(rect.left, rect.top)), toScreen(Offset(rect.right, rect.bottom)))

    companion object {
        fun of(
            area: ScreenRect,
            oriented: ImageSize,
        ): CropFit {
            val scale = min(area.width / oriented.width, area.height / oriented.height)
            val origin = area.center - Offset(oriented.width * scale / 2f, oriented.height * scale / 2f)
            return CropFit(origin, scale)
        }
    }
}

/** The part of [frame] a touch at [point] grabs, both on screen, or null when it misses the frame by more than [reach]. */
internal fun cropGrab(
    frame: ScreenRect,
    point: Offset,
    reach: Float,
): CropGrab? {
    // Inside the frame a handle keeps to its third of the side, so on a small frame the corners leave the sides free
    val insideX = min(reach, frame.width / THIRDS)
    val insideY = min(reach, frame.height / THIRDS)
    val left = point.x in (frame.left - reach)..(frame.left + insideX)
    val right = point.x in (frame.right - insideX)..(frame.right + reach)
    val top = point.y in (frame.top - reach)..(frame.top + insideY)
    val bottom = point.y in (frame.bottom - insideY)..(frame.bottom + reach)
    val inX = point.x in (frame.left - reach)..(frame.right + reach)
    val inY = point.y in (frame.top - reach)..(frame.bottom + reach)
    return when {
        left && top -> CropGrab.TopLeft
        right && top -> CropGrab.TopRight
        left && bottom -> CropGrab.BottomLeft
        right && bottom -> CropGrab.BottomRight
        left && inY -> CropGrab.Left
        right && inY -> CropGrab.Right
        top && inX -> CropGrab.Top
        bottom && inX -> CropGrab.Bottom
        frame.contains(point) -> CropGrab.Move
        else -> null
    }
}

/**
 * [start] with the grabbed edges moved by [delta], in oriented image pixels. A move slides the whole frame and stops
 * at the image edge, so it never shrinks the frame. Edges may cross, and the ViewModel puts them in order.
 */
internal fun cropDragged(
    start: CropRect,
    grab: CropGrab,
    delta: Offset,
    oriented: ImageSize,
): CropRect {
    if (grab == CropGrab.Move) {
        val dx = delta.x.coerceIn(-start.left, oriented.width - start.right)
        val dy = delta.y.coerceIn(-start.top, oriented.height - start.bottom)
        return CropRect(start.left + dx, start.top + dy, start.right + dx, start.bottom + dy)
    }
    return CropRect(
        left = if (grab.left) start.left + delta.x else start.left,
        top = if (grab.top) start.top + delta.y else start.top,
        right = if (grab.right) start.right + delta.x else start.right,
        bottom = if (grab.bottom) start.bottom + delta.y else start.bottom,
    )
}

/**
 * The image as the crop session shows it and the frame over it. A drag draws [CropState.edit]'s constrained frame
 * live and reports the dragged rect once on lift. A second finger or a cancelled stream reports nothing.
 */
@Composable
private fun CropCanvas(
    crop: CropState,
    imageSize: ImageSize,
    source: ImageBitmap?,
    onRectChange: (CropRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    var live by remember { mutableStateOf<CropRect?>(null) }
    // A new frame from the ViewModel ends any drawn drag, such as one that a turn arrived in the middle of
    LaunchedEffect(crop) { live = null }
    val motion = remember { CropMotion() }
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    motion.follow(crop.edit, animate = motionScale > 0f)
    val progress = motion.progress
    LaunchedEffect(progress) { progress.animateTo(1f, tween(TURN_MILLIS, easing = LinearEasing)) }
    val currentCrop by rememberUpdatedState(crop)
    val currentOnRectChange by rememberUpdatedState(onRectChange)
    val density = LocalDensity.current
    val inset = with(density) { Layout.screenMargin.toPx() }
    val reach = with(density) { Sizes.touchTarget.toPx() / 2 }
    val maxExcluded = with(density) { MaxExcludedHeight.toPx() }
    BackGestureExclusions { canvas ->
        val area = ScreenRect(inset, inset, canvas.width - inset, canvas.height - inset)
        cropExclusions(CropFit.of(area, crop.orientedSize).toScreen(crop.rect), reach, maxExcluded)
    }
    Canvas(
        modifier =
            modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val session = currentCrop
                    val area = ScreenRect(inset, inset, size.width - inset, size.height - inset)
                    val fit = CropFit.of(area, session.orientedSize)
                    val start = session.rect
                    val grab = cropGrab(fit.toScreen(start), down.position, reach) ?: return@awaitEachGesture
                    down.consume()
                    var dragged: CropRect? = null
                    var cancelled = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1) {
                            cancelled = true
                            event.changes.forEach { it.consume() }
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            cancelled = change.isConsumed
                            break
                        }
                        val delta = (change.position - down.position) / fit.scale
                        dragged = cropDragged(start, grab, delta, session.orientedSize)
                        if (session.edit.constrained(dragged) != null) live = dragged
                        change.consume()
                    }
                    val shown = live
                    live = null
                    if (!cancelled && dragged != null && shown != null) currentOnRectChange(shown)
                    if (cancelled) awaitAllUp()
                }
            },
    ) {
        val area = ScreenRect(inset, inset, size.width - inset, size.height - inset)
        motion.area = area
        val fit = CropFit.of(area, crop.orientedSize)
        val shown = live?.let { crop.edit.constrained(it) } ?: crop.rect
        val frame = motion.frame(fit.toScreen(shown))
        // A squeezed or turning image leaves parts of the frame bare, which must read as the surround, not the canvas
        if (motion.moving) clipRect(frame.left, frame.top, frame.right, frame.bottom) { drawRect(OverlayColors.mask) }
        if (source != null) {
            val matrix = sourceToCropScreen(imageSize, crop, fit, motion.current(), area.center)
            drawOutputImage(source, imageSize, matrix, FilterQuality.Medium)
        }
        drawCropFrame(frame)
    }
}

private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.awaitAllUp() {
    while (awaitPointerEvent().changes.any { it.pressed }) Unit
}

/**
 * Source pixels to the crop canvas: flips, turns and straighten of the session, without its crop, then [motion] about
 * [centre] while a turn or flip animates.
 */
private fun sourceToCropScreen(
    imageSize: ImageSize,
    crop: CropState,
    fit: CropFit,
    motion: ImageMotion,
    centre: Offset,
): Matrix {
    val transform = crop.transform.copy(crop = null)

    fun map(
        x: Float,
        y: Float,
    ): Offset {
        val oriented = sourceToOutput(Point(x, y), imageSize, transform)
        return motion.apply(fit.toScreen(Offset(oriented.x, oriented.y)), centre)
    }
    val origin = map(0f, 0f)
    val unitX = map(1f, 0f) - origin
    val unitY = map(0f, 1f) - origin
    return Matrix().apply {
        values[Matrix.ScaleX] = unitX.x
        values[Matrix.SkewY] = unitX.y
        values[Matrix.SkewX] = unitY.x
        values[Matrix.ScaleY] = unitY.y
        values[Matrix.TranslateX] = origin.x
        values[Matrix.TranslateY] = origin.y
    }
}

/**
 * Frame 12's frame: the mask outside it, thirds, a white edge, and white handles just outside the corners and the
 * middle of each side.
 */
private fun DrawScope.drawCropFrame(frame: ScreenRect) {
    val overlay = OverlayColors
    clipRect(frame.left, frame.top, frame.right, frame.bottom, clipOp = ClipOp.Difference) {
        drawRect(overlay.mask)
    }
    val hairline = Strokes.hairline.toPx()
    for (i in 1..2) {
        val x = frame.left + frame.width * i / THIRDS
        val y = frame.top + frame.height * i / THIRDS
        drawRect(overlay.paperSoft, Offset(x, frame.top), Size(hairline, frame.height))
        drawRect(overlay.paperSoft, Offset(frame.left, y), Size(frame.width, hairline))
    }
    val edge = Strokes.overlayKeyline.toPx()
    drawRect(
        overlay.paper,
        Offset(frame.left + edge / 2, frame.top + edge / 2),
        Size(frame.width - edge, frame.height - edge),
        style = Stroke(edge),
    )
    val thick = ComponentSizes.cropHandleThickness.toPx()
    // A small frame gets shorter handles, so the corners and the sides stay apart
    val length = ComponentSizes.cropCornerLength.toPx()
    val armX = min(length, frame.width / THIRDS)
    val armY = min(length, frame.height / THIRDS)
    val (l, t, r, b) = listOf(frame.left - thick, frame.top - thick, frame.right + thick, frame.bottom + thick)
    listOf(
        Offset(l, t) to Offset(1f, 1f),
        Offset(r, t) to Offset(-1f, 1f),
        Offset(l, b) to Offset(1f, -1f),
        Offset(r, b) to Offset(-1f, -1f),
    ).forEach { (corner, inward) ->
        listOf(Offset(inward.x * armX, inward.y * thick), Offset(inward.x * thick, inward.y * armY)).forEach { arm ->
            val bar = rectFrom(corner, corner + arm)
            drawRect(overlay.paper, bar.topLeft, bar.size)
        }
    }
    val side = ComponentSizes.cropSideLength.toPx()
    val sideX = min(side, frame.width / THIRDS)
    val sideY = min(side, frame.height / THIRDS)
    val radius = CornerRadius(thick / 2)
    val centre = frame.center
    listOf(
        rectFrom(Offset(centre.x - sideX / 2, t), Offset(centre.x + sideX / 2, frame.top)),
        rectFrom(Offset(centre.x - sideX / 2, frame.bottom), Offset(centre.x + sideX / 2, b)),
        rectFrom(Offset(l, centre.y - sideY / 2), Offset(frame.left, centre.y + sideY / 2)),
        rectFrom(Offset(frame.right, centre.y - sideY / 2), Offset(r, centre.y + sideY / 2)),
    ).forEach { drawRoundRect(overlay.paper, it.topLeft, it.size, radius) }
}

private fun rectFrom(
    a: Offset,
    b: Offset,
): ScreenRect = ScreenRect(min(a.x, b.x), min(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))

private const val THIRDS = 3
private const val MAX_STRAIGHTEN = 45f

private const val STEPS_PER_DEGREE = 10
private const val STRAIGHTEN_STEP = 1f / STEPS_PER_DEGREE

// The degrees between two major ticks: 50 of the ruler's 300 dp over its 90 degrees
private val STRAIGHTEN_MARK_DEGREES =
    2 * MAX_STRAIGHTEN * ComponentSizes.rulerMajorSpacing.value / ComponentSizes.straightenWidth.value

// ProgressBarRangeInfo counts only the steps between the ends, 899 for tenths from -45 to 45
private val STRAIGHTEN_STEPS = (2 * MAX_STRAIGHTEN * STEPS_PER_DEGREE).roundToInt() - 1
