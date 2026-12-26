package moe.nikableh.censorka.editor

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.TextAlignment
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.box
import moe.nikableh.censorka.render.AndroidTextPainter
import moe.nikableh.censorka.render.SetFont
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.editor.TextTab
import moe.nikableh.censorka.ui.editor.TypingState
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Callbacks of typing on the image and of the Text sheet. */
data class TextActions(
    val onWordsType: (String) -> Unit = {},
    /** More was typed or pasted than a text holds. */
    val onWordsRefuse: () -> Unit = {},
    val onTypingDone: () -> Unit = {},
    val onSettingsClick: () -> Unit = {},
    val onTabSelect: (TextTab) -> Unit = {},
    val onLookChange: (TextLook) -> Unit = {},
    val onSizeChange: (Float) -> Unit = {},
    val fonts: FontActions = FontActions(),
)

/**
 * The field that takes the words of [typing], over the place the canvas draws them. Its own letters are clear, so what
 * is seen is the layer itself, and the field adds the caret, the selection and the line under a word the keyboard is
 * still composing. [onReveal] gets the text's place on the screen, or the
 * caret's when the whole text does not fit [freeArea], and the zoom that makes its line tall enough to
 * read, when the words, their look or the caret change and when [freeArea] does. It gets nothing while that is null. While [sheetOpen] the keyboard may leave without ending the typing.
 */
@Composable
internal fun TypingField(
    typing: TypingState,
    sheetOpen: Boolean,
    freeArea: Rect?,
    font: SetFont,
    sourceToScreen: Matrix,
    screenScale: Float,
    actions: TextActions,
    onReveal: (spot: Rect, zoomChange: Float) -> Unit,
) {
    val text = typing.text
    val look = text.look
    val density = LocalDensity.current
    val currentActions by rememberUpdatedState(actions)
    val state = remember { TextFieldState(text.words) }
    var layout by remember { mutableStateOf<() -> TextLayoutResult?>({ null }) }
    val place = FieldPlace(text, sourceToScreen, screenScale)
    val currentPlace by rememberUpdatedState(place)
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        val result = snapshotFlow { layout() }.filterNotNull().first()
        val caret = result.getOffsetForPosition(currentPlace.fieldPoint(typing.tapped, result.size.height.toFloat()))
        state.edit { selection = TextRange(caret.coerceAtMost(length)) }
    }
    LaunchedEffect(sheetOpen) {
        if (sheetOpen) return@LaunchedEffect
        focus.requestFocus()
        keyboard?.show()
    }
    LaunchedEffect(Unit) { snapshotFlow { state.text.toString() }.collect { currentActions.onWordsType(it) } }
    EndOfTyping(sheetOpen) { currentActions.onTypingDone() }

    val leastLine = with(density) { LeastLine.toPx() }
    val margin = with(density) { Spacing.s16.toPx() }
    val currentOnReveal by rememberUpdatedState(onReveal)
    LaunchedEffect(freeArea) {
        if (freeArea == null) return@LaunchedEffect
        // A selection's handles stay under the finger that drags them
        snapshotFlow { layout()?.takeIf { state.selection.collapsed }?.let { it to state.selection.end } }
            .filterNotNull()
            // The words are laid out anew at each zoom, also at those of the glide that this starts
            .distinctUntilChangedBy { (result, at) -> Triple(result.layoutInput.text, at, currentPlace.text) }
            .collect { (result, at) ->
                val caret = result.getCursorRect(at.coerceAtMost(result.layoutInput.text.length))
                val height = result.size.height.toFloat()
                val whole = currentPlace.onScreen(Rect(0f, 0f, result.size.width.toFloat(), height), height).inflate(margin)
                val line = currentPlace.text.size * currentPlace.text.look.lineSpacing * currentPlace.screenScale
                val zoomChange = if (line < leastLine) leastLine / line else 1f
                val fits = whole.width * zoomChange <= freeArea.width && whole.height * zoomChange <= freeArea.height
                currentOnReveal(if (fits) whole else currentPlace.onScreen(caret, height).inflate(margin), zoomChange)
            }
    }

    val label = stringResource(R.string.text_words)
    val composing = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize()) {
        UnlearningKeyboard {
            BasicTextField(
                state = state,
                modifier =
                    Modifier
                        .placedAt(place)
                        .focusRequester(focus)
                        .semantics { contentDescription = label }
                        .drawBehind {
                            val range = state.composition ?: return@drawBehind
                            layout()?.let { drawComposing(it, range, composing) }
                        },
                inputTransformation = {
                    if (length > TextLook.MAX_WORDS) {
                        revertAllChanges()
                        currentActions.onWordsRefuse()
                    }
                },
                outputTransformation = if (look.capitals) Capitals else null,
                textStyle = with(density) { fieldStyle(look, font, place.fontSize.toSp()) },
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = if (look.capitals) KeyboardCapitalization.Characters else KeyboardCapitalization.Sentences,
                    ),
                onTextLayout = { layout = it },
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/** The same lines [moe.nikableh.censorka.render.AndroidTextPainter] sets, with clear letters. */
private fun fieldStyle(
    look: TextLook,
    font: SetFont,
    size: TextUnit,
): TextStyle =
    TextStyle(
        color = Color.Transparent,
        fontSize = size,
        fontFamily = FontFamily(font.typeface),
        letterSpacing = (look.letterSpacing / 100f).em,
        textGeometricTransform = if (font.slants) TextGeometricTransform(skewX = AndroidTextPainter.SLANT) else null,
        textAlign =
            when (look.alignment) {
                TextAlignment.Left -> TextAlign.Left
                TextAlignment.Centre -> TextAlign.Center
                TextAlignment.Right -> TextAlign.Right
            },
        lineHeight = look.lineSpacing.em,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        textMotion = TextMotion.Animated,
    )

/**
 * Where the field for [text] lies. It is laid out upright, [fontSize] pixels to the text's size, and turned, mirrored and
 * scaled by [rest], and across by the text's stretch too, onto the text's box.
 */
private class FieldPlace(
    val text: LayerShape.Text,
    private val sourceToScreen: Matrix,
    val screenScale: Float,
) {
    private val across = (text.box.width - text.look.paddingAcross * 2).coerceAtLeast(0f)
    private val down = text.box.height
    private val onScreen = text.size * screenScale

    // Neither a glyph nor a long line grows past what a layout can hold, however far the view is zoomed in
    val fontSize = minOf(onScreen, MAX_FONT, MAX_SIDE / (across + ROOM * 2), MAX_SIDE / down)
    val rest = onScreen / fontSize

    private val room = ROOM * fontSize
    val width = across * fontSize + room * if (text.look.alignment == TextAlignment.Centre) 2 else 1

    /** The middle of the words across the field, which keeps [room] for letters on the sides they grow to. */
    val middle = across * fontSize / 2 + if (text.look.alignment == TextAlignment.Left) 0f else room

    private val radians = text.frame.rotationDegrees * PI.toFloat() / 180
    val centre = screenAt(0f, 0f)
    private val right = screenAt(cos(radians), sin(radians)) - centre
    private val below = (screenAt(-sin(radians), cos(radians)) - centre) * if (text.flipped) -1f else 1f
    val degrees = atan2(right.y, right.x) * 180 / PI.toFloat()
    val mirror = if (right.x * below.y - right.y * below.x < 0) -1f else 1f

    private fun screenAt(
        x: Float,
        y: Float,
    ): Offset = sourceToScreen.map(Offset(text.frame.center.x + x, text.frame.center.y + y))

    /** The place in the field, [height] tall, of a [point] of the image. */
    fun fieldPoint(
        point: Point,
        height: Float,
    ): Offset {
        val x = point.x - text.frame.center.x
        val y = point.y - text.frame.center.y
        val along = x * cos(radians) + y * sin(radians)
        val upright = (y * cos(radians) - x * sin(radians)) * if (text.flipped) -1 else 1
        val scale = fontSize / text.size
        return Offset(middle + along * scale / text.stretch, height / 2 + upright * scale)
    }

    /** The box on the screen round [rect] of the field, [height] tall. */
    fun onScreen(
        rect: Rect,
        height: Float,
    ): Rect {
        val step = fontSize / text.size

        fun at(corner: Offset) = centre + right * ((corner.x - middle) / step * text.stretch) + below * ((corner.y - height / 2) / step)
        val corners = listOf(rect.topLeft, rect.topRight, rect.bottomLeft, rect.bottomRight).map(::at)
        return Rect(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y })
    }

    private companion object {
        const val MAX_FONT = 256f
        const val MAX_SIDE = 30_000f

        /** Room for the next letter, in sizes, so a line never wraps before the box has grown for it. */
        const val ROOM = 1.2f
    }
}

private fun Modifier.placedAt(place: FieldPlace): Modifier =
    layout { measurable, _ ->
        val placeable = measurable.measure(Constraints.fixedWidth(place.width.roundToInt().coerceAtLeast(1)))
        // It takes no room of its own, since a zoomed text may reach far past the window
        layout(0, 0) {
            val pivot = Offset(place.middle, placeable.height / 2f)
            placeable.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(pivot.x / placeable.width, 0.5f)
                translationX = place.centre.x - pivot.x
                translationY = place.centre.y - pivot.y
                rotationZ = place.degrees
                scaleX = place.rest * place.text.stretch
                scaleY = place.rest * place.mirror
            }
        }
    }

/** One capital for each small letter. A letter with two for a capital, such as ß, moves the caret with it. */
private val Capitals =
    OutputTransformation {
        for (at in length - 1 downTo 0) {
            val letter = charAt(at)
            val capital = letter.toString().uppercase()
            if (capital != letter.toString()) replace(at, at + 1, capital)
        }
    }

private fun DrawScope.drawComposing(
    result: TextLayoutResult,
    range: TextRange,
    colour: Color,
) {
    val length = result.layoutInput.text.length
    val from = range.min.coerceAtMost(length)
    val to = range.max.coerceAtMost(length)
    if (from == to) return
    val thickness =
        result.layoutInput.style.fontSize
            .toPx() * COMPOSING_THICKNESS
    for (line in result.getLineForOffset(from)..result.getLineForOffset(to)) {
        val start = result.getHorizontalPosition(max(from, result.getLineStart(line)), usePrimaryDirection = true)
        val end = result.getHorizontalPosition(min(to, result.getLineEnd(line, visibleEnd = true)), usePrimaryDirection = true)
        val y = result.getLineBaseline(line) + thickness * 2.5f
        drawLine(colour, Offset(start, y), Offset(end, y), thickness)
    }
}

/** Asks the keyboard to learn nothing from what is typed in [content]. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun UnlearningKeyboard(content: @Composable () -> Unit) {
    val interceptor =
        remember {
            PlatformTextInputInterceptor { request, next ->
                next.startInputMethod { attributes ->
                    request.createInputConnection(attributes).also {
                        attributes.imeOptions = attributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    }
                }
            }
        }
    InterceptPlatformTextInput(interceptor, content)
}

/**
 * Calls [onEnd] when the user closes the keyboard, which the Back gesture does without telling the app, and when the app
 * goes out of sight. With a hardware keyboard none was ever open, and typing goes on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EndOfTyping(
    sheetOpen: Boolean,
    onEnd: () -> Unit,
) {
    val visible = WindowInsets.isImeVisible
    val focused = LocalWindowInfo.current.isWindowFocused
    val currentOnEnd by rememberUpdatedState(onEnd)
    var opened by remember(sheetOpen) { mutableStateOf(false) }
    LaunchedEffect(visible, sheetOpen, focused) {
        when {
            sheetOpen || !focused -> Unit
            visible -> opened = true
            opened -> currentOnEnd()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { currentOnEnd() }
}

/** The view while words are typed. It follows the text, and goes back to where it was unless the user moved it. */
@Stable
internal class TypingView(
    private val view: CanvasViewState,
    private val scope: CoroutineScope,
) {
    private var before: ViewTarget? = null
    private var moves = 0
    private var glide: Job? = null

    /** Brings [spot], a place on the screen, into [area] and zooms by [zoomChange]. */
    fun show(
        spot: Rect,
        fit: CanvasFit,
        area: Rect,
        zoomChange: Float,
    ) {
        val target = view.revealTarget(spot, fit, area, zoomChange)
        if (target == view.target) return
        if (before == null) {
            before = view.target
            moves = view.moves
        }
        glideTo(target)
    }

    fun goBack() {
        val start = before ?: return
        before = null
        if (view.moves == moves) glideTo(start)
    }

    private fun glideTo(target: ViewTarget) {
        glide?.cancel()
        glide = scope.launch { view.glideTo(target) }
    }
}

/** What stands over the keyboard while words are typed, or at the bottom edge without one. */
@Composable
internal fun TypingBar(
    actions: TextActions,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.text_settings)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = Layout.screenMargin),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        RowIconButton(R.drawable.ic_tune, label, actions.onSettingsClick)
        CheckButton(stringResource(R.string.action_done), actions.onTypingDone)
    }
}

/** How much of the screen [TypingBar] takes over the keyboard. */
internal val TypingBarHeight = Spacing.s8 + Sizes.controlLarge + Spacing.s8

/** A line lower than this is hard to type in. */
private val LeastLine = Spacing.s24

private const val COMPOSING_THICKNESS = 0.05f
