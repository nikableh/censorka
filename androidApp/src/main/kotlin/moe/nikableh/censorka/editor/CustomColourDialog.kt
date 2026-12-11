package moe.nikableh.censorka.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.then
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.input.KeyboardCapitalization
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.theme.ArtColors
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.SpecGaps
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.DialogScrim
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.text
import kotlin.math.roundToInt

/**
 * Frame 33. The square and the hue slider write the hex field, and the hex field is what the ViewModel checks and
 * confirms. Hue and saturation are kept here, so the slider still moves while the colour is black or grey.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomColourDialog(
    dialog: EditorDialog.CustomColour,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val field = rememberTextFieldState(dialog.text)
    val start = remember { Hsv.of(parseHex(dialog.text) ?: dialog.currentRgb) }
    var hue by remember { mutableFloatStateOf(start.hue) }
    var saturation by remember { mutableFloatStateOf(start.saturation) }
    var value by remember { mutableFloatStateOf(start.value) }
    val currentOnTextChange by rememberUpdatedState(onTextChange)

    fun writeHex() {
        val hex = hexOf(Hsv(hue, saturation, value).rgb())
        if (field.text.toString() != hex) field.edit { replace(0, length, hex) }
    }

    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect { text ->
            currentOnTextChange(text)
            val rgb = parseHex(text) ?: return@collect
            if (rgb == Hsv(hue, saturation, value).rgb()) return@collect
            val typed = Hsv.of(rgb)
            // Grey has no hue and black no saturation, so those keep what the square and slider last had
            if (typed.saturation > 0f && typed.value > 0f) hue = typed.hue
            if (typed.value > 0f) saturation = typed.saturation
            value = typed.value
        }
    }

    BasicAlertDialog(onDismissRequest = onDismiss, modifier = modifier) {
        DialogScrim()
        Surface(
            modifier = Modifier.width(ComponentSizes.dialogWidth),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = Elevations.level4,
        ) {
            Column(modifier = Modifier.padding(start = Spacing.s24, top = Spacing.s24, end = Spacing.s24, bottom = Spacing.s20)) {
                SheetTitle(stringResource(R.string.custom_colour_title))
                SaturationValueSquare(
                    hue = hue,
                    saturation = saturation,
                    value = value,
                    onChange = { s, v ->
                        saturation = s
                        value = v
                        writeHex()
                    },
                    modifier = Modifier.padding(top = Spacing.s16),
                )
                HueSlider(
                    hue = hue,
                    onChange = {
                        hue = it
                        writeHex()
                    },
                    modifier = Modifier.padding(top = Spacing.s16),
                )
                val newRgb = parseHex(field.text.toString())
                Row(
                    modifier = Modifier.padding(top = Spacing.s16),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
                ) {
                    ColourPair(dialog.currentRgb, newRgb ?: dialog.currentRgb)
                    HexField(field = field, modifier = Modifier.weight(1f))
                }
                (dialog.confirm as? Availability.Unavailable)?.let {
                    ReasonText(it.reason.text(), Modifier.padding(top = Spacing.s8))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.s24),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
                ) {
                    DialogButton(stringResource(R.string.action_cancel), true, onDismiss)
                    DialogButton(stringResource(R.string.action_done), dialog.confirm.isAvailable, onConfirm)
                }
            }
        }
    }
}

@Composable
private fun DialogButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = Sizes.control),
        contentPadding = PaddingValues(horizontal = Spacing.s12),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = if (enabled) MaterialTheme.colorScheme.primary else CensorkaTheme.colors.onSurfaceDisabled,
        )
    }
}

@Composable
private fun SaturationValueSquare(
    hue: Float,
    saturation: Float,
    value: Float,
    onChange: (saturation: Float, value: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnChange by rememberUpdatedState(onChange)
    val label = stringResource(R.string.custom_colour_square)
    val overlay = CensorkaTheme.colors.overlay
    Canvas(
        modifier =
            modifier
                .fillMaxWidth()
                .height(SpecGaps.colourSquareHeight)
                .clip(MaterialTheme.shapes.large)
                .semantics { contentDescription = label }
                .pointerInput(Unit) {
                    dragAnywhere { change ->
                        val s = (change.position.x / size.width).coerceIn(0f, 1f)
                        val v = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                        currentOnChange(s, v)
                    }
                },
    ) {
        // The ends are the HSV values a finger picks there, so the bottom is value 0, not the overlay ink
        drawRect(Brush.horizontalGradient(listOf(Hsv(hue, 0f, 1f).color(), Hsv(hue, 1f, 1f).color())))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Hsv(hue, 0f, 0f).color())))
        val knob = Offset(saturation * size.width, (1f - value) * size.height)
        val radius = SpecGaps.colourKnob.toPx() / 2
        drawCircle(Hsv(hue, saturation, value).color(), radius, knob)
        drawCircle(overlay.paper, radius - Strokes.thick.toPx() / 2, knob, style = Stroke(Strokes.thick.toPx()))
        drawCircle(overlay.ink, radius + Strokes.hairline.toPx() / 2, knob, style = Stroke(Strokes.hairline.toPx()))
    }
}

@Composable
private fun HueSlider(
    hue: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnChange by rememberUpdatedState(onChange)
    val label = stringResource(R.string.custom_colour_hue)
    val handle = MaterialTheme.colorScheme.onSurface
    Canvas(
        modifier =
            modifier
                .fillMaxWidth()
                .height(Sizes.control)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(hue, 0f..MAX_HUE)
                    setProgress { target ->
                        currentOnChange(target.coerceIn(0f, MAX_HUE))
                        true
                    }
                }.pointerInput(Unit) {
                    dragAnywhere { change -> currentOnChange((change.position.x / size.width).coerceIn(0f, 1f) * MAX_HUE) }
                },
    ) {
        val track = ComponentSizes.sliderTrack.toPx()
        val top = (size.height - track) / 2
        drawRoundRect(
            Brush.horizontalGradient(ArtColors.hues),
            Offset(0f, top),
            Size(size.width, track),
            CornerRadius(track / 2),
        )
        val handleWidth = ComponentSizes.sliderHandleWidth.toPx()
        val x = (hue / MAX_HUE * size.width).coerceIn(handleWidth / 2, size.width - handleWidth / 2)
        drawRoundRect(handle, Offset(x - handleWidth / 2, 0f), Size(handleWidth, size.height), CornerRadius(handleWidth / 2))
    }
}

@Composable
private fun ColourPair(
    currentRgb: Int,
    newRgb: Int,
) {
    Row(
        modifier =
            Modifier
                .size(SpecGaps.colourPairWidth, Sizes.controlLarge)
                .clip(MaterialTheme.shapes.medium)
                .border(Strokes.hairline, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
    ) {
        Box(Modifier.weight(1f).fillMaxHeight().background(Color(OPAQUE or currentRgb)))
        Box(Modifier.weight(1f).fillMaxHeight().background(Color(OPAQUE or newRgb)))
    }
}

@Composable
private fun HexField(
    field: TextFieldState,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.custom_colour_hex)
    BasicTextField(
        state = field,
        modifier = modifier.semantics { contentDescription = label },
        inputTransformation =
            InputTransformation.maxLength(HEX_DIGITS).then {
                if (!asCharSequence().all { it.isHexDigit() }) revertAllChanges()
            },
        textStyle = CensorkaTheme.extras.monoLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        decorator = { inner ->
            Row(
                modifier =
                    Modifier
                        .height(Sizes.controlLarge)
                        .border(Strokes.hairline, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = Spacing.s12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "#", style = CensorkaTheme.extras.monoLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(Modifier.padding(start = Spacing.s2)) { inner() }
            }
        },
    )
}

/** Reports every position while one finger is down, from the first touch on. */
private suspend fun PointerInputScope.dragAnywhere(onPosition: (PointerInputChange) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        onPosition(down)
        down.consume()
        do {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (change.pressed) {
                onPosition(change)
                change.consume()
            }
        } while (change.pressed)
    }
}

/** Hue in degrees, saturation and value from 0 to 1. */
private data class Hsv(
    val hue: Float,
    val saturation: Float,
    val value: Float,
) {
    fun color(): Color = Color.hsv(hue.coerceIn(0f, MAX_HUE - 0.01f), saturation, value)

    fun rgb(): Int {
        val c = color()
        return ((c.red * 255).roundToInt() shl 16) or ((c.green * 255).roundToInt() shl 8) or (c.blue * 255).roundToInt()
    }

    companion object {
        fun of(rgb: Int): Hsv {
            val out = FloatArray(3)
            android.graphics.Color.RGBToHSV((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF, out)
            return Hsv(out[0], out[1], out[2])
        }
    }
}

private fun parseHex(text: String): Int? =
    text
        .trim()
        .removePrefix("#")
        .takeIf { it.length == HEX_DIGITS }
        ?.toIntOrNull(HEX)

private fun hexOf(rgb: Int): String = (rgb and 0xFFFFFF).toString(HEX).uppercase().padStart(HEX_DIGITS, '0')

private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

private const val MAX_HUE = 360f
private const val HEX = 16
private const val HEX_DIGITS = 6
private const val OPAQUE = 0xFF000000.toInt()
