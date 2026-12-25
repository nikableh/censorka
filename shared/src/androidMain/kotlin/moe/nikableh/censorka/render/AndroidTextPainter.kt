package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.TextAlignment
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.geometry.TextBox
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.TextPainter
import moe.nikableh.censorka.domain.text.FontTraits
import moe.nikableh.censorka.domain.text.traits
import moe.nikableh.censorka.platform.AppDispatchers
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Lays every text out at one size, [EM], and lets the canvas scale it, so no size rounds a letter's width its own way. */
class AndroidTextPainter(
    private val fonts: AndroidFonts,
    private val dispatchers: AppDispatchers,
) : TextPainter {
    companion object {
        /** The lean Android gives letters that have none of their own, a little under the 15 degrees of `skewX(-0.25)`. */
        const val SLANT = -0.2f
    }

    override fun traits(font: TextFont): FontTraits? = fonts.traits(font)

    override fun measure(
        words: String,
        look: TextLook,
    ): TextBox = Lines(words, look, fonts.set(look)).box

    override suspend fun draw(
        text: LayerShape.Text,
        rect: PixelRect,
        originX: Float,
        originY: Float,
        scale: Float,
    ): Pixels =
        withContext(dispatchers.compute) {
            val bitmap = createBitmap(rect.width, rect.height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                canvas.translate(-rect.left.toFloat(), -rect.top.toFloat())
                canvas.scale(scale, scale)
                canvas.translate(text.frame.center.x - originX, text.frame.center.y - originY)
                canvas.rotate(text.frame.rotationDegrees)
                if (text.flipped) canvas.scale(1f, -1f)
                canvas.scale(text.size / EM, text.size / EM)
                Lines(text.words, text.look, fonts.set(text.look))
                    .draw(canvas, TextBox(text.frame.width / text.size, text.frame.height / text.size))
                val pixels = Pixels(rect.width, rect.height)
                bitmap.getPixels(pixels.argb, 0, rect.width, 0, 0, rect.width, rect.height)
                pixels
            } finally {
                bitmap.recycle()
            }
        }
}

/** The lines of a text set in [font], [EM] pixels to its size. */
private class Lines(
    words: String,
    private val look: TextLook,
    private val font: SetFont,
) {
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            textSize = EM
            typeface = font.typeface
            hinting = Paint.HINTING_OFF
            letterSpacing = look.letterSpacing / 100f
            if (font.slants) textSkewX = AndroidTextPainter.SLANT
        }
    private val lines = look.shown(words).split('\n')
    private val widths = lines.map(paint::measureText)
    private val widest = max(widths.max(), EM * LEAST_WIDTH)

    val box =
        TextBox(
            width = widest / EM + look.paddingAcross * 2,
            height = lines.size * look.lineSpacing + look.paddingDown * 2,
        )

    /** Draws round the middle of [box], which the canvas has at its origin. */
    fun draw(
        canvas: Canvas,
        box: TextBox,
    ) {
        val width = box.width * EM
        val height = box.height * EM
        val background = look.background
        if (background.on) {
            val radius = min(width, height) / 2 * background.roundness / 100
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = opaque(background.rgb) }
            canvas.drawRoundRect(-width / 2, -height / 2, width / 2, height / 2, radius, radius, fill)
        }
        val layer = if (look.opacity < 100) canvas.saveLayerAlpha(null, look.opacity * 255 / 100) else canvas.save()
        if (!font.found) {
            val fit = min(1f, (width - look.paddingAcross * 2 * EM) / widest)
            canvas.scale(fit, fit)
        }
        if (look.shadow.on) drawShadow(canvas)
        if (look.outline.on) {
            drawLetters(
                canvas,
                Paint(paint).apply {
                    outlined(Paint.Style.STROKE)
                    color = opaque(look.outline.rgb)
                },
            )
        }
        drawLetters(canvas, paint.apply { color = opaque(look.rgb) })
        canvas.restoreToCount(layer)
    }

    private fun drawShadow(canvas: Canvas) {
        val shadow = look.shadow
        val shade =
            Paint(paint).apply {
                if (look.outline.on) outlined(Paint.Style.FILL_AND_STROKE)
                color = opaque(shadow.rgb)
                // An emoji keeps its own colours under a paint's colour alone
                colorFilter = PorterDuffColorFilter(opaque(shadow.rgb), PorterDuff.Mode.SRC_IN)
                if (shadow.blur > 0) maskFilter = BlurMaskFilter(blurRadius(EM * shadow.blur / 400), BlurMaskFilter.Blur.NORMAL)
            }
        val angle = Math.toRadians(shadow.angle.toDouble())
        val distance = EM * shadow.distance / 100
        canvas.withSave {
            translate((distance * cos(angle)).toFloat(), (distance * sin(angle)).toFloat())
            drawLetters(this, shade)
        }
    }

    private fun Paint.outlined(style: Paint.Style) {
        this.style = style
        strokeWidth = EM * look.outline.thickness / 100
        strokeJoin = Paint.Join.ROUND
    }

    private fun drawLetters(
        canvas: Canvas,
        paint: Paint,
    ) {
        val metrics = this.paint.fontMetrics
        val step = look.lineSpacing * EM
        val top = -lines.size * step / 2
        lines.forEachIndexed { index, line ->
            val left =
                when (look.alignment) {
                    TextAlignment.Left -> -widest / 2
                    TextAlignment.Centre -> -widths[index] / 2
                    TextAlignment.Right -> widest / 2 - widths[index]
                }
            val baseline = top + step * index + (step - metrics.ascent - metrics.descent) / 2

            // The paint's own flags take the place of these lines from an emoji's font where the line has one
            fun rule(
                position: Float,
                thickness: Float,
            ) = canvas.drawRect(left, baseline + position, left + widths[index], baseline + position + thickness, paint)
            if (look.underline) rule(this.paint.underlinePosition, this.paint.underlineThickness)
            canvas.drawText(line, left, baseline, paint)
            if (look.strikethrough) rule(this.paint.strikeThruPosition, this.paint.strikeThruThickness)
        }
    }
}

/** Skia turns a blur's radius into this sigma by `radius * 0.57735 + 0.5`. */
private fun blurRadius(sigma: Float): Float = max((sigma - 0.5f) / 0.57735f, 0.01f)

private fun opaque(rgb: Int): Int = rgb or (0xFF shl 24)

private const val EM = 100f

/** A line with no letters yet is this wide, in sizes, so its box can be seen and held. */
private const val LEAST_WIDTH = 0.3f
