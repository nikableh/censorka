package moe.nikableh.censorka.editor

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.withSaveLayer
import moe.nikableh.censorka.theme.ComponentSizes

/**
 * Scrolls what does not fit, with the ends that hide something shaded. With [onControls] the shade covers the controls
 * alone, for a row whose controls have their own containers and may float over the image.
 */
@Composable
internal fun Modifier.shadedScroll(
    scroll: ScrollState,
    vertical: Boolean,
    onControls: Boolean = false,
): Modifier =
    then(if (onControls) Modifier.ownLayer(scroll) else Modifier)
        .shadedEnds(scroll, vertical, MaterialTheme.colorScheme.outlineVariant, onControls)
        .then(if (vertical) Modifier.verticalScroll(scroll) else Modifier.horizontalScroll(scroll))

/**
 * Shades each end the content can still scroll to, since the edge often falls between two controls and nothing looks
 * cut off. The shade grows with the first pixels scrolled, so it never pops in.
 */
private fun Modifier.shadedEnds(
    scroll: ScrollState,
    vertical: Boolean,
    shade: Color,
    onControls: Boolean,
): Modifier =
    drawWithContent {
        drawContent()
        val length = if (vertical) size.height else size.width
        val full = ComponentSizes.scrollShade.toPx()
        val start = minOf(full, scroll.value.toFloat())
        val end = minOf(full, (scroll.maxValue - scroll.value).toFloat())
        val clear = shade.copy(alpha = 0f)

        fun shadeBand(
            from: Float,
            to: Float,
            colors: List<Color>,
        ) {
            val topLeft = if (vertical) Offset(0f, from) else Offset(from, 0f)
            val band = if (vertical) Size(size.width, to - from) else Size(to - from, size.height)
            val brush = if (vertical) Brush.verticalGradient(colors, from, to) else Brush.horizontalGradient(colors, from, to)
            drawRect(brush, topLeft, band, blendMode = if (onControls) BlendMode.SrcAtop else BlendMode.SrcOver)
        }
        if (start > 0f) shadeBand(0f, start, listOf(shade, clear))
        if (end > 0f) shadeBand(length - end, length, listOf(clear, shade))
    }

/** Draws a row that scrolls apart from what is behind it, with room above and below for its controls' shadows. */
private fun Modifier.ownLayer(scroll: ScrollState): Modifier =
    drawWithContent {
        if (scroll.maxValue == 0) {
            drawContent()
        } else {
            val room = ComponentSizes.scrollShade.toPx()
            drawIntoCanvas { canvas ->
                canvas.withSaveLayer(Rect(0f, -room, size.width, size.height + room), Paint()) { drawContent() }
            }
        }
    }
