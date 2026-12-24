package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Strokes
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** The ticks of a dial across its whole width: a minor one every 10 dp and a major one every 50, counted from [zero]. */
internal fun DrawScope.drawDialTicks(
    zero: Float,
    minor: Color,
    major: Color,
) {
    val step = ComponentSizes.rulerMinorSpacing.toPx()
    val every = (ComponentSizes.rulerMajorSpacing.toPx() / step).roundToInt()
    // A tick right on an edge stays when rounding puts it a hair past it
    val first = ceil(-zero / step - ON_EDGE).toInt()
    val last = floor((size.width - zero) / step + ON_EDGE).toInt()
    for (i in first..last) {
        val big = i.mod(every) == 0
        val length = (if (big) ComponentSizes.straightenMajorTick else ComponentSizes.straightenMinorTick).toPx()
        val tick = (if (big) Strokes.regular else Strokes.hairline).toPx()
        drawRect(
            color = if (big) major else minor,
            topLeft = Offset(zero + i * step - tick / 2f, (size.height - length) / 2f),
            size = Size(tick, length),
        )
    }
}

/** The line at [x] that a dial's value is read at, centred on the dial's height. */
internal fun DrawScope.drawDialMarker(
    x: Float,
    color: Color,
    height: Float = size.height,
) {
    val width = ComponentSizes.sliderHandleWidth.toPx()
    drawRoundRect(color, Offset(x - width / 2f, (size.height - height) / 2f), Size(width, height), CornerRadius(width / 2f))
}

private const val ON_EDGE = 0.01f
