package moe.nikableh.censorka.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.nikableh.censorka.domain.geometry.ZERO_DETENT_CATCH_DEGREES
import moe.nikableh.censorka.domain.geometry.ZERO_DETENT_RELEASE_DEGREES
import moe.nikableh.censorka.editor.CORNERS_MILLIS
import moe.nikableh.censorka.editor.FORM_SLIDE_MILLIS
import moe.nikableh.censorka.editor.FlipEasing
import moe.nikableh.censorka.editor.StandardEasing
import moe.nikableh.censorka.editor.TURN_MILLIS
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

/** Fails when the Kotlin theme drifts from docs/theme-tokens.json, or when a token has no Kotlin value. */
class ThemeTokensTest {
    private val tokens: JsonObject =
        Json.parseToJsonElement(File("../docs/theme-tokens.json").readText()).jsonObject

    private fun group(path: String): JsonObject = path.split('.').fold(tokens) { obj, key -> obj.getValue(key).jsonObject }

    private fun JsonObject.tokenKeys() = keys.filterNot { it.startsWith("_") || it == "use" }

    private fun number(element: JsonElement): Double? = (element as? JsonPrimitive)?.doubleOrNull

    @Test
    fun colorRoles() {
        val json = group("color")
        assertEquals("colour roles", json.tokenKeys().toSet(), LightRoles.byName.keys)
        assertEquals("colour roles", json.tokenKeys().toSet(), DarkRoles.byName.keys)
        for (key in json.tokenKeys()) {
            val role = json.getValue(key).jsonObject
            assertColor("color.$key.light", role.getValue("light").jsonPrimitive.content, LightRoles.byName.getValue(key))
            assertColor("color.$key.dark", role.getValue("dark").jsonPrimitive.content, DarkRoles.byName.getValue(key))
        }
    }

    @Test
    fun overlayColors() {
        val json = group("overlay")
        assertEquals(json.tokenKeys().toSet(), OverlayColors.byName.keys)
        for (key in json.tokenKeys()) {
            val value =
                json
                    .getValue(key)
                    .jsonObject
                    .getValue("value")
                    .jsonPrimitive.content
            assertColor("overlay.$key", value, OverlayColors.byName.getValue(key))
        }
    }

    @Test
    fun typography() {
        val json = group("typography.styles")
        assertEquals(json.tokenKeys().toSet(), TypeTokens.byName.keys)
        for (key in json.tokenKeys()) {
            val spec = json.getValue(key).jsonObject
            val style: TextStyle = TypeTokens.byName.getValue(key)
            assertEquals("$key size", spec.double("size"), style.fontSize.value.toDouble(), 0.0)
            assertEquals("$key lineHeight", spec.double("lineHeight"), style.lineHeight.value.toDouble(), 0.0)
            assertEquals("$key weight", spec.double("weight").toInt(), style.fontWeight?.weight)
            assertEquals("$key tracking", spec.double("tracking"), style.letterSpacing.value.toDouble(), 0.0001)
            val mono = key.startsWith("mono")
            assertEquals("$key family", if (mono) RobotoMono else RobotoFlex, style.fontFamily)
        }
    }

    @Test
    fun shapes() {
        val json = group("shape")
        val numeric = json.tokenKeys().filter { number(json.getValue(it).jsonObject.getValue("value")) != null }
        assertEquals(numeric.toSet(), Radii.byName.keys)
        numeric.forEach { assertDp("shape.$it", json.getValue(it).jsonObject.double("value"), Radii.byName.getValue(it)) }
    }

    @Test
    fun dimensions() {
        assertGroup("spacing", Spacing.byName)
        assertGroup("size", Sizes.byName)
        assertGroup("icon", IconSizes.byName, ignore = setOf("strokeWidth", "strokeWidthCheck"))
        assertGroup("stroke", Strokes.byName)
    }

    @Test
    fun layoutAndComponents() {
        Layout.byName.forEach { (path, value) -> assertDp("layout.$path", leaf("layout.$path"), value) }
        assertDp("components.dialog.width", leaf("components.dialog.width"), ComponentSizes.dialogWidth)
        val art = numbersIn(group("components.emptyState").getValue("art").jsonPrimitive.content)
        assertDp("components.emptyState.art", art[0], ComponentSizes.emptyStateArt)
        assertDp("components.emptyState.art with a card", art[1], ComponentSizes.emptyStateArtWithCard)
        assertDp("components.radio.ring", leaf("components.radio.ring"), ComponentSizes.radioRing)
        assertDp("components.radio.dot", leaf("components.radio.dot"), ComponentSizes.radioDot)
        assertDp("components.topBarButton.width", leaf("components.topBarButton.width"), ComponentSizes.topBarButtonWidth)
        assertDp("components.badge.minSize", leaf("components.badge.minSize"), ComponentSizes.badgeMin)
        assertDp("components.tooltip.height", leaf("components.tooltip.height"), ComponentSizes.tooltipHeight)
        assertDp("components.menu.width", leaf("components.menu.width"), ComponentSizes.menuWidth)
        val divider = numbersIn(text("components.toolbar.divider"))
        assertDp("components.toolbar.divider height", divider[1], ComponentSizes.toolbarDividerHeight)
        assertDp("components.scrollShade.size", numbersIn(text("components.scrollShade.size"))[0], ComponentSizes.scrollShade)
        val handle = numbersIn(text("components.sheet.handle"))
        assertDp("components.sheet.handle width", handle[0], ComponentSizes.sheetHandleWidth)
        assertDp("components.sheet.handle height", handle[1], ComponentSizes.sheetHandleHeight)
        assertDp("components.styleCard.height", leaf("components.styleCard.height"), ComponentSizes.styleCardHeight)
        assertDp("components.styleCard.tile", numbersIn(text("components.styleCard.tile"))[0], ComponentSizes.styleCardTile)
        assertDp("components.swatch.dot", leaf("components.swatch.dot"), ComponentSizes.swatchDot)
        assertDp("components.slider.track", leaf("components.slider.track"), ComponentSizes.sliderTrack)
        assertDp("components.slider.handle width", numbersIn(text("components.slider.handle"))[0], ComponentSizes.sliderHandleWidth)
        assertDp("components.swatch.selectedDot", leaf("components.swatch.selectedDot"), ComponentSizes.swatchSelectedDot)
    }

    @Test
    fun plainComponentSizes() {
        val prose = setOf("emptyState.art", "emptyState.artWithCard")
        (ComponentSizes.byName - prose).forEach { (path, value) -> assertDp("components.$path", leaf("components.$path"), value) }
        assertEquals("components.magnifier.zoom", leaf("components.magnifier.zoom"), ComponentSizes.MAGNIFIER_ZOOM.toDouble(), 0.0)
        assertColor("components.magnifier.shadowColor", text("components.magnifier.shadowColor"), ComponentSizes.magnifierShadow)
    }

    private fun text(path: String): String =
        group(path.substringBeforeLast('.')).getValue(path.substringAfterLast('.')).jsonPrimitive.content

    @Test
    fun elevations() {
        val json = group("elevation")
        mapOf("level1" to Elevations.level1, "level2" to Elevations.level2, "level3" to Elevations.level3, "level4" to Elevations.level4)
            .forEach { (key, value) ->
                val compose =
                    json
                        .getValue(key)
                        .jsonObject
                        .getValue("compose")
                        .jsonPrimitive.content
                assertDp("elevation.$key", numbersIn(compose).first(), value)
            }
    }

    @Test
    fun sheetShadow() {
        listOf("light", "dark").forEach { theme ->
            val css = text("elevation.sheet.$theme")
            val (offsetY, blur) = Regex("""(-?\d+)px""").findAll(css).map { it.groupValues[1].toDouble() }.toList()
            assertDp("elevation.sheet.$theme offset", offsetY, SheetShadow.offsetY)
            assertDp("elevation.sheet.$theme blur", blur, SheetShadow.blur)
            assertColor("elevation.sheet.$theme colour", css.substringAfter("rgba"), SheetShadow.color)
            val panel = text("elevation.dockedPanel.$theme")
            val (panelY, panelBlur) = Regex("""(-?\d+)px""").findAll(panel).map { it.groupValues[1].toDouble() }.toList()
            assertDp("elevation.dockedPanel.$theme offset", panelY, PanelShadow.offsetY)
            assertDp("elevation.dockedPanel.$theme blur", panelBlur, PanelShadow.blur)
            assertColor("elevation.dockedPanel.$theme colour", panel.substringAfter("rgba"), PanelShadow.color)
        }
    }

    @Test
    fun motion() {
        // Constants only. The rest loads the Path in ScreenMotion, so ScreenMotionThemeTokensTest checks it under Robolectric
        val screen = group("motion.screen")
        assertEquals(screen.double("moveMillis"), ScreenMotion.MOVE_MILLIS.toDouble(), 0.0)
        assertEquals(screen.double("openFadeDelayMillis"), ScreenMotion.OPEN_FADE_DELAY_MILLIS.toDouble(), 0.0)
        assertEquals(screen.double("openFadeMillis"), ScreenMotion.OPEN_FADE_MILLIS.toDouble(), 0.0)
        assertEquals(screen.double("closeFadeDelayMillis"), ScreenMotion.CLOSE_FADE_DELAY_MILLIS.toDouble(), 0.0)
        assertEquals(screen.double("closeFadeMillis"), ScreenMotion.CLOSE_FADE_MILLIS.toDouble(), 0.0)
        assertEquals(screen.double("backScale"), ScreenMotion.BACK_SCALE.toDouble(), 1e-6)
        assertEquals(screen.double("backReleaseMillis"), ScreenMotion.BACK_RELEASE_MILLIS.toDouble(), 0.0)
        assertEquals(screen.double("backReleaseFadeShare"), ScreenMotion.BACK_RELEASE_FADE_SHARE.toDouble(), 1e-6)
        assertEquals(leaf("motion.screen.backScrimAlpha.light"), ScreenMotion.BACK_SCRIM_ALPHA_LIGHT.toDouble(), 1e-6)
        assertEquals(leaf("motion.screen.backScrimAlpha.dark"), ScreenMotion.BACK_SCRIM_ALPHA_DARK.toDouble(), 1e-6)
        assertEquals(screen.double("backSeekMillis"), ScreenMotion.BACK_SEEK_MILLIS.toDouble(), 0.0)

        assertEquals(leaf("motion.cropTurn.millis"), TURN_MILLIS.toDouble(), 0.0)
        assertEquals(leaf("motion.cropCorners.millis"), CORNERS_MILLIS.toDouble(), 0.0)
        assertCurve("standard", StandardEasing)
        assertCurve("flip", FlipEasing)
        assertEquals(leaf("motion.formSlide.millis"), FORM_SLIDE_MILLIS.toDouble(), 0.0)
        assertEquals(leaf("motion.zeroDetent.catchDegrees"), ZERO_DETENT_CATCH_DEGREES.toDouble(), 0.0)
        assertEquals(leaf("motion.zeroDetent.releaseDegrees"), ZERO_DETENT_RELEASE_DEGREES.toDouble(), 0.0)
    }

    @Test
    fun swipeToDelete() {
        val swipe = group("motion.swipeToDelete")
        assertDp("breakAt", swipe.double("breakAt"), SwipeMotion.breakAt)
        assertDp("leaveVelocity", swipe.double("leaveVelocity"), SwipeMotion.leaveVelocity)
        assertEquals(swipe.double("catchShare"), SwipeMotion.CATCH_SHARE.toDouble(), 1e-6)
        assertEquals(swipe.double("heldShare"), SwipeMotion.HELD_SHARE.toDouble(), 1e-6)
        assertEquals(swipe.getValue("neighbourShares").jsonArray.map { it.jsonPrimitive.float }, SwipeMotion.neighbourShares)
        assertEquals(swipe.double("fadeFrom"), SwipeMotion.FADE_FROM.toDouble(), 1e-6)
        assertEquals(swipe.double("popVelocity"), SwipeMotion.POP_VELOCITY.toDouble(), 0.0)
        mapOf(
            "catchUp" to SwipeMotion.catchUp,
            "back" to SwipeMotion.back,
            "pop" to SwipeMotion.pop,
            "leave" to SwipeMotion.leave,
            "closeUp" to SwipeMotion.closeUp,
        ).forEach { (name, spec) ->
            val spring = spec as SpringSpec<*>
            assertEquals("$name damping", leaf("motion.swipeToDelete.$name.damping"), spring.dampingRatio.toDouble(), 1e-6)
            assertEquals("$name stiffness", leaf("motion.swipeToDelete.$name.stiffness"), spring.stiffness.toDouble(), 0.0)
        }
        assertEquals("{spacing.${SwipeMotion.gap.value.toInt()}}", text("components.swipeBin.gap"))
    }

    private fun assertCurve(
        name: String,
        actual: Easing,
    ) {
        val (x1, y1, x2, y2) = group("motion.easing.$name").getValue("cubic").jsonArray.map { it.jsonPrimitive.float }
        val expected = CubicBezierEasing(x1, y1, x2, y2)
        for (step in 0..CURVE_SAMPLES) {
            val fraction = step.toFloat() / CURVE_SAMPLES
            assertEquals("motion.easing.$name at $fraction", expected.transform(fraction), actual.transform(fraction), 1e-4f)
        }
    }

    private fun leaf(path: String): Double {
        val parent = group(path.substringBeforeLast('.'))
        return number(parent.getValue(path.substringAfterLast('.')))
            ?: error("$path is not a number")
    }

    private fun assertGroup(
        name: String,
        kotlin: Map<String, Dp>,
        ignore: Set<String> = emptySet(),
    ) {
        val json = group(name)
        val keys = json.tokenKeys().filter { it !in ignore && number(json.getValue(it)) != null }
        assertEquals("$name tokens", keys.toSet(), kotlin.keys)
        keys.forEach { assertDp("$name.$it", json.getValue(it).jsonPrimitive.double, kotlin.getValue(it)) }
    }

    private fun JsonObject.double(key: String) = getValue(key).jsonPrimitive.double

    private fun numbersIn(text: String) = Regex("""\d+(\.\d+)?""").findAll(text).map { it.value.toDouble() }.toList()

    private fun assertDp(
        name: String,
        expected: Double,
        actual: Dp,
    ) = assertEquals(name, expected, actual.value.toDouble(), 0.0)

    private fun assertColor(
        name: String,
        css: String,
        actual: Color,
    ) {
        val expected =
            if (css.startsWith("#")) {
                (0xFF000000 or css.removePrefix("#").toLong(16)).toInt()
            } else {
                val (r, g, b, a) = numbersIn(css)
                ((a * 255).roundToInt() shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
            }
        assertEquals(name, Integer.toHexString(expected), Integer.toHexString(actual.toArgb()))
    }

    private companion object {
        const val CURVE_SAMPLES = 20
    }
}
