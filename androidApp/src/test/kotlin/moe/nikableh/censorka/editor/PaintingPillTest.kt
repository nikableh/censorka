package moe.nikableh.censorka.editor

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Test

class PaintingPillTest {
    private val bold = SpanStyle(fontWeight = FontWeight.Bold)

    @Test
    fun aNameFoundEarlierInTheSentenceIsBoldWhereTheNameGoes() {
        val shown = withBoldName("Adding to \uE000, 3 strokes", "to", bold)

        assertEquals("Adding to to, 3 strokes", shown.text)
        val span = shown.spanStyles.single()
        assertEquals(10 until 12, span.start until span.end)
    }

    @Test
    fun aTranslationWithoutTheNameShowsAsWritten() {
        val shown = withBoldName("Next stroke", "Stroke 2", bold)

        assertEquals("Next stroke", shown.text)
        assertEquals(0, shown.spanStyles.size)
    }
}
