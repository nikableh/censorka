package moe.nikableh.censorka.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import kotlinx.coroutines.CompletableDeferred
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.CurrentLayer
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.draw
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.placedImage
import moe.nikableh.censorka.domain.geometry.rotated
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * A layer the finger drags while its next render has not landed. Its pixels lie inside its outline where the finger has
 * it, and the place it left shows what is under it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class HeldLayerTest {
    @get:Rule
    val compose = createComposeRule()

    private val editState = CanvasEditState()
    private val viewState = CanvasViewState()
    private val renders: EditorPixels = EditorFixtures.pixels(Document(EditorFixtures.imageSize))
    private val empty = Document(EditorFixtures.imageSize)
    private var state by mutableStateOf<EditorUiState.Ready?>(null)
    private var images by mutableStateOf<EditorImages?>(null)

    /** While set, no render lands. */
    private var gate: CompletableDeferred<Unit>? = null

    private var patches = true
    private var looks: CompletableDeferred<Unit>? = null

    private val pixels: EditorPixels =
        object : EditorPixels by renders {
            override suspend fun livePatch(
                from: Document,
                to: Document,
                visible: PixelRect,
                screenScale: Float,
            ): LivePatch? {
                gate?.await()
                if (!patches) return null
                return renders.livePatch(from, to, visible, screenScale)
            }

            override suspend fun heldLook(
                images: EditorImages,
                to: Document,
                held: LayerId,
                visible: PixelRect,
                screenScale: Float,
                kept: HeldLook?,
            ): HeldLook? {
                gate?.await()
                looks?.await()
                return renders.heldLook(images, to, held, visible, screenScale, kept)
            }
        }

    private val blur = RedactionStyle.Blur(0.4f)
    private val pixelate = RedactionStyle.Pixelate(0.4f)
    private val solid = RedactionStyle.Solid(0x205080)

    @Test
    fun aMovedBlurFillsItsNewPlace() = moves(empty.addLayer(box(300f, 420f, 300f, 200f, blur)))

    @Test
    fun aMovedPixelateFillsItsNewPlace() = moves(empty.addLayer(box(300f, 420f, 300f, 200f, pixelate)))

    @Test
    fun aMovedSolidAreaLooksAsItWill() = moves(empty.addLayer(box(300f, 420f, 300f, 200f, solid)), exact = true)

    @Test
    fun aMovedSmartFillLooksAsItWill() = moves(empty.addLayer(box(300f, 420f, 300f, 200f, RedactionStyle.SmartFill)), smooth = 4)

    @Test
    fun aMovedImageLooksAsItWill() = moves(empty.addLayer(empty.placedImage(ImageId("picture"), EditorFixtures.pictureSize)), exact = true)

    /** Three blurs of different strength in one group, where the place one leaves lies under another. */
    @Test
    fun aMovedBlurUncoversNoWeakerOne() {
        for (opacity in listOf(1f, 0.6f)) {
            val blurs = listOf(0f to Point(260f, 380f), 1f to Point(400f, 440f), 0.19f to Point(290f, 540f))
            val document =
                blurs.fold(empty) { document, (strength, at) ->
                    val (next, layer) = document.addLayer(box(at.x, at.y, 240f, 200f, RedactionStyle.Blur(strength)))
                    next.updateLayer(layer.id) { it.copy(previewOpacity = opacity) }
                }
            for (layer in document.layers) {
                for (by in listOf(Point(30f, 24f), Point(-30f, -24f))) {
                    val shape = layer.shape.translated(by)
                    val (live, final) = drag(document, layer, shape)
                    val was = inside(layer.shape)
                    val covers = inside(shape)
                    val beside = (document.layers - layer).map { inside(it.shape) }
                    val off = live.argb.indices.count { i -> was[i] && !covers[i] && beside.any { it[i] } && live.differs(final, i, 45) }
                    assertTrue("$off pixels that $layer left by $by show the weaker blur", off <= ALLOWED)
                    free()
                }
            }
        }
    }

    @Test
    fun aTranslucentBlurInAGroupKeepsItsOpacity() {
        val (one, layer) = empty.addLayer(box(300f, 420f, 300f, 200f, RedactionStyle.Blur(1f)))
        val (two, beside) = one.addLayer(box(420f, 520f, 200f, 300f, RedactionStyle.Blur(0.19f)))
        val document = listOf(layer, beside).fold(two) { all, at -> all.updateLayer(at.id) { it.copy(previewOpacity = 0.5f) } }
        val shape = layer.shape.translated(Point(1f, 0f))
        val (live, final) = drag(document, layer, shape)
        assertSame(live, final)
        free()
    }

    @Test
    fun aMovedFreehandStrokeFillsItsNewPlace() {
        val points = listOf(Point(180f, 380f), Point(300f, 450f), Point(420f, 400f))
        moves(empty.addLayer(LayerShape.Stroke.single(points, 90f, EndCaps.Round, style = blur)))
    }

    @Test
    fun aLayerUnderASolidOneStaysUnderIt() {
        val (document, layer) = empty.addLayer(box(300f, 420f, 300f, 200f, solid))
        val covered = document.addLayer(box(420f, 520f, 120f, 420f, RedactionStyle.Solid(0xC03020))).first
        moves(covered to layer, exact = true)
    }

    @Test
    fun aLayerUnderATranslucentOneShowsThroughIt() {
        val (document, layer) = empty.addLayer(box(300f, 420f, 300f, 200f, solid))
        val (covered, over) = document.addLayer(box(420f, 520f, 120f, 420f, RedactionStyle.Solid(0xC03020)))
        moves(covered.updateLayer(over.id) { it.copy(previewOpacity = 0.5f) } to layer, exact = true)
    }

    @Test
    fun aTranslucentLayerKeepsItsOpacity() {
        val (document, layer) = empty.addLayer(box(300f, 420f, 300f, 200f, solid))
        moves(document.updateLayer(layer.id) { it.copy(previewOpacity = 0.4f) } to layer, exact = true)
    }

    @Test
    fun aResizedBlurFillsItsOutline() {
        val (document, layer) = empty.addLayer(box(300f, 420f, 300f, 200f, blur))
        changes(document, layer, box(350f, 470f, 400f, 300f, blur))
    }

    @Test
    fun aTurnedBlurFillsItsOutline() {
        val (document, layer) = empty.addLayer(box(330f, 460f, 300f, 200f, blur))
        changes(document, layer, layer.shape.rotated(Point(330f, 460f), 50f))
    }

    @Test
    fun aLengthenedStrokeFillsItsOutline() {
        fun line(end: Float) = LayerShape.Stroke.single(listOf(Point(200f, 440f), Point(end, 440f)), 90f, EndCaps.Round, style = solid)
        val (document, layer) = empty.addLayer(line(340f))
        changes(document, layer, line(520f), exact = true)
    }

    @Test
    fun aNewAreaFillsItsOutlineBeforeItsFirstRender() {
        for (style in listOf(blur, pixelate, solid, RedactionStyle.SmartFill)) {
            start(empty, EditorTool.Select, style = style)
            settle()
            gate = CompletableDeferred()
            val area = RegionPrimitive.Rectangle(Point(330f, 460f), 300f, 200f)
            editState.area = area
            val live = capture()
            editState.area = null
            val shape = LayerShape.Region(listOf(RegionPart(CombineOp.Add, area)), style)
            finish(empty.draw(shape, CurrentLayer.Pending())!!.document, null)
            val final = capture()
            // The dashed line round an area being drawn is no part of the picture
            assertNoLines(live, final, inside(shape), SMOOTH)
            free()
        }
    }

    @Test
    fun aLiftKeepsTheLayerWhereItIsUntilThePreviewLands() {
        val (document, layer) = empty.addLayer(box(300f, 420f, 300f, 200f, solid))
        val moved = document.updateLayer(layer.id) { it.copy(shape = layer.shape.translated(move)) }
        start(document, EditorTool.Pointer, layer.id)
        settle()
        gate = CompletableDeferred()
        editState.layers = listOf(LiveLayer(layer.id, layer.shape.translated(move)))
        compose.waitForIdle()
        editState.committed = CommittedEdit(moved, document)
        editState.layers = emptyList()
        val lifted = capture()
        state = ready(moved, EditorTool.Pointer, layer.id)
        val recorded = capture()
        finish(moved, layer.id)
        val final = capture()
        assertSame(lifted, final)
        assertSame(recorded, final)
        free()
    }

    /** The next area is made ready after a lift, which must not take the last one off the canvas. */
    @Test
    fun aNewAreaStaysWhileTheNextIsMadeReady() {
        start(empty, EditorTool.Select, style = solid)
        settle()
        val area = RegionPrimitive.Rectangle(Point(330f, 460f), 300f, 200f)
        val drawn = empty.draw(LayerShape.Region(listOf(RegionPart(CombineOp.Add, area)), solid), CurrentLayer.Pending())!!.document
        editState.area = area
        compose.waitForIdle()
        patches = false
        editState.committed = CommittedEdit(drawn, empty)
        editState.area = null
        compose.waitForIdle()
        state = ready(drawn, EditorTool.Select, null, solid)
        settle()
        val waiting = capture()
        images = EditorFixtures.images(drawn)
        assertSame(waiting, capture())
    }

    /** A slider is no drag, so its layer waits for no colours made ready for one. */
    @Test
    fun aNewStrengthOfTheSelectedLayerShowsBeforeThePreview() {
        val (document, layer) = empty.addLayer(box(300f, 420f, 300f, 200f, pixelate))
        start(document, EditorTool.Pointer, layer.id)
        settle()
        val weaker = document.updateLayer(layer.id) { it.copy(shape = it.shape.withStyle(RedactionStyle.Pixelate(0.1f))) }
        val held = CompletableDeferred<Unit>().also { looks = it }
        state = ready(weaker, EditorTool.Pointer, layer.id)
        val live = capture()
        held.complete(Unit)
        finish(weaker, layer.id)
        assertSame(live, capture())
    }

    private fun moves(
        from: Pair<Document, Layer>,
        exact: Boolean = false,
        smooth: Int = SMOOTH,
    ) = changes(from.first, from.second, from.second.shape.translated(move), exact, smooth)

    /** Drags [layer] to [shape] with every render held back, and compares the canvas with the recorded result. */
    private fun changes(
        document: Document,
        layer: Layer,
        shape: LayerShape,
        exact: Boolean = false,
        smooth: Int = SMOOTH,
    ) {
        val (live, final) = drag(document, layer, shape)
        if (exact) assertSame(live, final) else assertFilled(live, final, shape, smooth)
        free()
    }

    /** The canvas with [layer] dragged to [shape] and no render since, and with the recorded result. Ends with [free]. */
    private fun drag(
        document: Document,
        layer: Layer,
        shape: LayerShape,
    ): Pair<Shot, Shot> {
        start(document, EditorTool.Pointer, layer.id)
        settle()
        gate = CompletableDeferred()
        editState.layers = listOf(LiveLayer(layer.id, shape))
        val live = capture()
        editState.layers = emptyList()
        finish(document.updateLayer(layer.id) { it.copy(shape = shape) }, layer.id)
        return live to capture()
    }

    /** [live] is what [final] is outside [shape], and inside it shows none of the sharp lines of the image. */
    private fun assertFilled(
        live: Shot,
        final: Shot,
        shape: LayerShape,
        smooth: Int = SMOOTH,
    ) {
        val inside = inside(shape)
        val beside = inside.indices.count { !inside[it] && live.moved(final, it) }
        assertTrue("$beside pixels outside the outline show something else", beside <= ALLOWED)
        assertNoLines(live, final, inside, smooth)
    }

    private fun assertNoLines(
        live: Shot,
        final: Shot,
        inside: BooleanArray,
        smooth: Int,
    ) {
        // Overlaid handles and lines are the same in both, so only where the two differ is an effect that lags
        val sharp =
            inside.indices.count { i ->
                inside[i] && inside.getOrElse(i + 1) { false } && live.differs(final, i, TOLERANCE) &&
                    abs(live.level(i) - live.level(i + 1)) > smooth && abs(final.level(i) - final.level(i + 1)) <= smooth
            }
        assertTrue("$sharp pixels inside the outline show the image", sharp <= ALLOWED + inside.count { it } / 50)
    }

    private fun assertSame(
        live: Shot,
        final: Shot,
    ) {
        val differs = live.argb.indices.count { live.moved(final, it) }
        assertTrue("$differs pixels changed when the preview landed", differs <= ALLOWED)
    }

    /** The pixels [shape] covers on screen, found by drawing it in two colours. */
    private fun inside(shape: LayerShape): BooleanArray {
        fun drawn(rgb: Int): Shot {
            finish(empty.addLayer(shape.withStyle(RedactionStyle.Solid(rgb))).first, null)
            return capture()
        }
        val one = drawn(0xFF00FF)
        val other = drawn(0x00FF00)
        return BooleanArray(one.argb.size) { one.differs(other, it, 0) }
    }

    private fun start(
        document: Document,
        tool: EditorTool,
        selected: LayerId? = null,
        style: RedactionStyle = blur,
    ) {
        val first = state == null
        images = EditorFixtures.images(document)
        state = ready(document, tool, selected, style)
        if (first) {
            compose.setContent {
                CensorkaTheme(darkTheme = false) {
                    EditorScreen(
                        state = state!!,
                        images = images,
                        comparing = false,
                        viewState = viewState,
                        actions = EditorActions(),
                        toolState = remember { CanvasToolState() },
                        editState = editState,
                        pixels = pixels,
                    )
                }
            }
        }
    }

    /** Waits for the render a layer or tool gets before a finger lands. */
    private fun settle() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    private fun finish(
        document: Document,
        selected: LayerId?,
    ) {
        images = EditorFixtures.images(document)
        state = ready(document, if (selected == null) EditorTool.Hand else EditorTool.Pointer, selected)
    }

    private fun free() {
        gate?.complete(Unit)
        gate = null
        compose.waitForIdle()
    }

    private fun ready(
        document: Document,
        tool: EditorTool,
        selected: LayerId?,
        style: RedactionStyle = blur,
    ): EditorUiState.Ready {
        val history = History.start(document)
        return if (selected == null) {
            EditorFixtures.ready(history, newLayerStyle = style, magnifier = false, tool = tool)
        } else {
            EditorFixtures.ready(
                history,
                newLayerStyle = style,
                magnifier = false,
                tool = tool,
                selection = EditorFixtures.layerSelection(document, selected),
            )
        }
    }

    /** The canvas between the bars. */
    private fun capture(): Shot {
        compose.waitForIdle()
        val screen = compose.onRoot().captureToImage().asAndroidBitmap()
        val argb = IntArray(screen.width * (screen.height / 2))
        screen.getPixels(argb, 0, screen.width, 0, screen.height / 5, screen.width, screen.height / 2)
        return Shot(argb, screen.width)
    }

    private fun box(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        style: RedactionStyle,
    ) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(x, y), width, height))), style)

    private class Shot(
        val argb: IntArray,
        val width: Int,
    ) {
        fun level(index: Int): Int = argb[index] shr 8 and 0xFF

        fun differs(
            other: Shot,
            index: Int,
            by: Int,
        ): Boolean = (0..16 step 8).any { abs((argb[index] shr it and 0xFF) - (other.argb[index] shr it and 0xFF)) > by }

        /**
         * No pixel of [other] within [EDGE] of this one looks like it. An outline drawn live is sharper than the preview's,
         * which is stretched to the screen.
         */
        fun moved(
            other: Shot,
            index: Int,
        ): Boolean {
            if (!differs(other, index, TOLERANCE)) return false
            for (dy in -EDGE..EDGE) {
                for (dx in -EDGE..EDGE) {
                    val at = index + dy * width + dx
                    if (at in other.argb.indices &&
                        (0..16 step 8).all { abs((argb[index] shr it and 0xFF) - (other.argb[at] shr it and 0xFF)) <= TOLERANCE }
                    ) {
                        return false
                    }
                }
            }
            return true
        }
    }

    private companion object {
        val move = Point(90f, 70f)
        const val TOLERANCE = 12
        const val EDGE = 2
        const val SMOOTH = 40
        const val ALLOWED = 100
    }
}
