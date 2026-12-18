package moe.nikableh.censorka.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.PathEasing
import androidx.compose.ui.graphics.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The ScreenMotion values that load its emphasized Path, which ThemeTokensTest can't do without Robolectric. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenMotionThemeTokensTest {
    private val motion: JsonObject =
        Json
            .parseToJsonElement(File("../docs/theme-tokens.json").readText())
            .jsonObject
            .getValue("motion")
            .jsonObject
    private val screen = motion.getValue("screen").jsonObject
    private val easing = motion.getValue("easing").jsonObject

    @Test
    fun distances() {
        assertEquals(screen.getValue("shift").jsonPrimitive.double, ScreenMotion.shift.value.toDouble(), 0.0)
        assertEquals(screen.getValue("backMargin").jsonPrimitive.double, ScreenMotion.backMargin.value.toDouble(), 0.0)
    }

    @Test
    fun curves() {
        val (x1, y1, x2, y2) = curve("backGesture", "cubic").map { it.jsonPrimitive.float }
        assertSame("backGesture", CubicBezierEasing(x1, y1, x2, y2), ScreenMotion.backGesture)

        val segments = curve("emphasized", "path").map { s -> s.jsonArray.map { it.jsonPrimitive.float } }
        val path =
            Path().apply {
                moveTo(0f, 0f)
                for (s in segments) cubicTo(s[0], s[1], s[2], s[3], s[4], s[5])
            }
        assertSame("emphasized", PathEasing(path), ScreenMotion.emphasized)
    }

    private fun curve(
        name: String,
        key: String,
    ) = easing
        .getValue(name)
        .jsonObject
        .getValue(key)
        .jsonArray

    private fun assertSame(
        name: String,
        expected: Easing,
        actual: Easing,
    ) {
        for (step in 0..SAMPLES) {
            val fraction = step.toFloat() / SAMPLES
            assertEquals("motion.easing.$name at $fraction", expected.transform(fraction), actual.transform(fraction), 1e-4f)
        }
    }

    private companion object {
        const val SAMPLES = 20
    }
}
