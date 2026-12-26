package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.geometry.TextBox
import moe.nikableh.censorka.domain.text.FontTraits
import moe.nikableh.censorka.domain.text.FontWeights

/** Every letter is half as wide as it is high, and a text is drawn as its filled box. */
object FakeTextPainter : TextPainter {
    /** Phone fonts have one weight, and added ones are gone. */
    override fun traits(font: TextFont): FontTraits? =
        when (font) {
            is TextFont.BuiltIn -> FontTraits(FontWeights.Sliding(100..1000), 25..151, italic = true)
            is TextFont.Phone -> FontTraits(FontWeights.Steps(listOf(400)))
            is TextFont.Added -> null
        }

    override fun measure(
        words: String,
        look: TextLook,
    ): TextBox {
        val lines = words.split('\n')
        return TextBox(
            width = lines.maxOf { it.length }.coerceAtLeast(1) * 0.5f + look.paddingAcross * 2,
            height = lines.size * look.lineSpacing + look.paddingDown * 2,
        )
    }

    override suspend fun draw(
        text: LayerShape.Text,
        rect: PixelRect,
        originX: Float,
        originY: Float,
        scale: Float,
    ): Pixels {
        val pixels = Pixels(rect.width, rect.height)
        val left = (text.frame.center.x - text.frame.width / 2 - originX) * scale - rect.left
        val top = (text.frame.center.y - text.frame.height / 2 - originY) * scale - rect.top
        for (y in 0 until rect.height) {
            for (x in 0 until rect.width) {
                val inside = x + 0.5f - left in 0f..text.frame.width * scale && y + 0.5f - top in 0f..text.frame.height * scale
                if (inside) pixels.argb[y * rect.width + x] = text.look.rgb or (0xFF shl 24)
            }
        }
        return pixels
    }
}
