package moe.nikableh.censorka.start

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.theme.ArtColors
import moe.nikableh.censorka.theme.ComponentSizes

// Drawn on a 200 unit square, as in frame 1, and scaled as one picture.
private const val ART_UNITS = 200f

private const val BLOB =
    "M198 100L197.6 103.4L196.6 106.8L195 110L192.9 113.1L190.6 116L188.2 118.7L185.8 121.4L183.8 124L182.1 126.7" +
        "L180.8 129.4L180 132.3L179.6 135.4L179.5 138.8L179.6 142.3L179.7 146L179.6 149.7L179.2 153.4L178.4 156.9" +
        "L177 160.2L175.1 163L172.6 165.4L169.7 167.3L166.4 168.7L162.8 169.7L159.1 170.5L155.5 171L152 171.6" +
        "L148.7 172.2L145.7 173.2L143 174.5L140.5 176.2L138.2 178.3L136 180.8L133.8 183.6L131.5 186.5L129 189.3" +
        "L126.3 191.8L123.4 194L120.3 195.6L117 196.5L113.6 196.8L110.1 196.3L106.7 195.3L103.3 193.8L100 192" +
        "L96.9 190.1L93.8 188.3L90.9 186.7L88 185.5L85.1 184.7L82.1 184.4L78.9 184.6L75.6 185L72.1 185.7" +
        "L68.5 186.5L64.8 187L61.1 187.3L57.5 187.1L54.1 186.3L51 184.9L48.2 182.9L45.8 180.3L43.9 177.3" +
        "L42.2 174L40.9 170.5L39.7 167L38.5 163.6L37.3 160.5L35.9 157.7L34.1 155.3L32 153.1L29.5 151.2" +
        "L26.7 149.5L23.6 147.8L20.3 146L17.1 144.1L14.1 141.9L11.5 139.4L9.4 136.6L7.9 133.5L7.1 130.2" +
        "L6.9 126.7L7.3 123.1L8.2 119.5L9.4 116L10.7 112.5L12 109.2L13.1 106.1L13.8 103L14 100L13.8 97" +
        "L13.1 93.9L12 90.8L10.7 87.5L9.4 84L8.2 80.5L7.3 76.9L6.9 73.3L7.1 69.8L7.9 66.5L9.4 63.4" +
        "L11.5 60.6L14.1 58.1L17.1 55.9L20.3 54L23.6 52.2L26.7 50.5L29.5 48.8L32 46.9L34.1 44.7L35.9 42.3" +
        "L37.3 39.5L38.5 36.4L39.7 33L40.9 29.5L42.2 26L43.9 22.7L45.8 19.7L48.2 17.1L51 15.1L54.1 13.7" +
        "L57.5 12.9L61.1 12.7L64.8 13L68.5 13.5L72.1 14.3L75.6 15L78.9 15.4L82.1 15.6L85.1 15.3L88 14.5" +
        "L90.9 13.3L93.8 11.7L96.9 9.9L100 8L103.3 6.2L106.7 4.7L110.1 3.7L113.6 3.2L117 3.5L120.3 4.4" +
        "L123.4 6L126.3 8.2L129 10.7L131.5 13.5L133.8 16.4L136 19.2L138.2 21.7L140.5 23.8L143 25.5" +
        "L145.7 26.8L148.7 27.8L152 28.4L155.5 29L159.1 29.5L162.8 30.3L166.4 31.3L169.7 32.7L172.6 34.6" +
        "L175.1 37L177 39.8L178.4 43.1L179.2 46.6L179.6 50.3L179.7 54L179.6 57.7L179.5 61.2L179.6 64.6" +
        "L180 67.7L180.8 70.6L182.1 73.3L183.8 76L185.8 78.6L188.2 81.3L190.6 84L192.9 86.9L195 90" +
        "L196.6 93.2L197.6 96.6Z"

/** The redacted page on a scalloped blob, frame 1. */
@Composable
fun StartArt(
    modifier: Modifier = Modifier,
    size: Dp = ComponentSizes.emptyStateArt,
) {
    val blob = remember { PathParser().parsePathString(BLOB).toPath() }
    val blobColor = MaterialTheme.colorScheme.secondaryContainer
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shadow = if (darkTheme) ArtColors.pageShadowDark else ArtColors.pageShadowLight
    Canvas(modifier = modifier.size(size)) {
        scale(this.size.width / ART_UNITS, pivot = Offset.Zero) {
            drawPath(blob, blobColor)
            translate(52f, 38f) { page(shadow) }
        }
    }
}

private fun DrawScope.page(shadow: Color) {
    rotate(degrees = -8f, pivot = Offset(48f, 62f)) {
        val shadowPaint =
            android.graphics.Paint().apply {
                color = ArtColors.page.toArgb()
                setShadowLayer(7f * density, 0f, 6f * density, shadow.toArgb())
            }
        drawContext.canvas.nativeCanvas.drawRoundRect(0f, 0f, 96f, 124f, 6f, 6f, shadowPaint)
        bar(14f, 16f, 44f, 7f, ArtColors.heading, rounded = true)
        bar(14f, 32f, 68f, 5f, ArtColors.line, rounded = true)
        bar(10f, 44f, 62f, 12f, ArtColors.bar, rounded = false)
        bar(14f, 64f, 56f, 5f, ArtColors.line, rounded = true)
        bar(10f, 76f, 46f, 12f, ArtColors.bar, rounded = false)
        bar(14f, 98f, 68f, 5f, ArtColors.line, rounded = true)
    }
}

private fun DrawScope.bar(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    color: Color,
    rounded: Boolean,
) = drawRoundRect(
    color = color,
    topLeft = Offset(x, y),
    size = Size(width, height),
    cornerRadius = if (rounded) CornerRadius(2f) else CornerRadius.Zero,
)
