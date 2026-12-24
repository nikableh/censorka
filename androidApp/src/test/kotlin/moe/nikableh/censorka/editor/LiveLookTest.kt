package moe.nikableh.censorka.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.CurrentLayer
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokeTool
import moe.nikableh.censorka.domain.document.draw
import moe.nikableh.censorka.domain.document.drawStroke
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * What the canvas shows while a finger draws or drags, against what it shows once the preview of the recorded document
 * has landed. The whole screen above the options row is compared, so a look that is off beside the shape fails too.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class LiveLookTest {
    @get:Rule
    val compose = createComposeRule()

    private val toolState = CanvasToolState()
    private val editState = CanvasEditState()
    private val viewState = CanvasViewState()
    private val livePixels = EditorFixtures.pixels(Document(EditorFixtures.imageSize))
    private val empty = Document(EditorFixtures.imageSize)
    private var state by mutableStateOf<EditorUiState.Ready?>(null)
    private var images by mutableStateOf<EditorImages?>(null)

    /** Set to show the canvas with no live look. */
    private var pixels by mutableStateOf<EditorPixels?>(null)

    @Test
    fun aBlurStrokeLooksAsItWillOnLift() = strokeKeepsItsLook(empty, blur)

    @Test
    fun aPixelateStrokeLooksAsItWillOnLift() = strokeKeepsItsLook(empty, pixelate)

    @Test
    fun aSmartFillStrokeLooksAsItWillOnLift() = strokeKeepsItsLook(empty, RedactionStyle.SmartFill)

    @Test
    fun aStrokeUnderAHigherLayerIsHiddenByIt() {
        val (document, below) = empty.addLayer(line(200f, blur))
        val covered = document.addLayer(box(360f, 480f, 160f, 500f, RedactionStyle.Solid(0xC03020))).first
        strokeKeepsItsLook(covered, blur, CurrentLayer.Existing(below.id))
    }

    @Test
    fun aSolidStrokeUnderABlurIsBlurredByIt() {
        val (document, below) = empty.addLayer(line(200f, RedactionStyle.Solid()))
        val covered = document.addLayer(box(360f, 480f, 200f, 500f, blur)).first
        strokeKeepsItsLook(covered, RedactionStyle.Solid(), CurrentLayer.Existing(below.id))
    }

    @Test
    fun aBlurStrokeOverATouchingBlurJoinsIt() =
        strokeKeepsItsLook(empty.addLayer(box(360f, 560f, 260f, 200f, RedactionStyle.Blur(1f))).first, blur)

    @Test
    fun aPixelateStrokeOverATouchingPixelateJoinsIt() =
        strokeKeepsItsLook(empty.addLayer(box(360f, 560f, 260f, 200f, RedactionStyle.Pixelate(1f))).first, pixelate)

    @Test
    fun aStrokeInATranslucentLayerShowsItsOpacity() {
        val (document, layer) = empty.addLayer(line(300f, pixelate))
        val faint = document.updateLayer(layer.id) { it.copy(previewOpacity = 0.5f) }
        strokeKeepsItsLook(faint, pixelate, CurrentLayer.Existing(layer.id))
    }

    @Test
    fun anEraseLooksAsItWillOnLift() {
        for (style in listOf(blur, pixelate, RedactionStyle.Solid(), RedactionStyle.SmartFill)) {
            val below = empty.addLayer(line(420f, RedactionStyle.Solid(0x205080))).first
            val (document, layer) = below.addLayer(line(440f, style, width = 200f))
            strokeKeepsItsLook(document, null, CurrentLayer.Existing(layer.id))
        }
    }

    @Test
    fun aStrokeOnACroppedAndTurnedImageLooksAsItWillOnLift() {
        val turned = ImageTransform(quarterTurns = 1, flipHorizontal = true, straightenDegrees = 7f, crop = Rect(120f, 140f, 820f, 600f))
        strokeKeepsItsLook(empty.copy(transform = turned), pixelate)
    }

    @Test
    fun anAreaLooksAsItWillOnLift() {
        val area = RegionPrimitive.Ellipse(Point(360f, 480f), 380f, 260f, 20f)
        for (style in listOf(blur, pixelate)) {
            val shape = LayerShape.Region(listOf(RegionPart(CombineOp.Add, area)), style)
            val covered = empty.addLayer(line(480f, RedactionStyle.Solid())).first
            start(covered, style, EditorTool.Select, CurrentLayer.Pending())
            val before = capture()
            // The edge line of an area being drawn is no part of what it hides
            pixels = EditorPixels.None
            editState.area = area
            val line = capture()
            pixels = null
            val live = capture()
            editState.area = null
            finish(covered.draw(shape, CurrentLayer.Pending())!!.document)
            assertAlike(live, capture()) { line[it] == before[it] }
        }
    }

    @Test
    fun aDraggedLayerLooksAsItWillOnLift() {
        for (style in listOf(blur, pixelate)) {
            val (one, layer) = empty.addLayer(box(300f, 420f, 300f, 200f, style))
            val document = one.addLayer(box(420f, 520f, 120f, 420f, RedactionStyle.Solid(0x205080))).first
            val moved = layer.shape.translated(Point(70f, 60f))
            start(document, style, EditorTool.Pointer, CurrentLayer.Existing(layer.id), layer.id)
            editState.layers = listOf(LiveLayer(layer.id, moved))
            val live = capture()
            editState.layers = emptyList()
            finish(document.updateLayer(layer.id) { it.copy(shape = moved) }, EditorTool.Pointer, layer.id)
            assertAlike(live, capture())
        }
    }

    @Test
    fun aMergedLayerLooksAsItWillOnLift() {
        for (style in listOf(blur, pixelate)) {
            val drawn = empty.addLayer(box(300f, 420f, 300f, 200f, style)).first
            val (two, upper) = drawn.addLayer(line(440f, style))
            val (document, layer) = two.mergeDown(upper.id)!!
            strokeKeepsItsLook(document, null, CurrentLayer.Existing(layer.id))
            val higher = document.updateLayer(layer.id) { it.copy(shape = it.shape.translated(Point(0f, -170f))) }
            strokeKeepsItsLook(higher, style, CurrentLayer.Existing(layer.id))

            val moved = layer.shape.translated(Point(40f, 60f))
            start(document, style, EditorTool.Pointer, CurrentLayer.Existing(layer.id), layer.id)
            editState.layers = listOf(LiveLayer(layer.id, moved))
            val live = capture()
            editState.layers = emptyList()
            finish(document.updateLayer(layer.id) { it.copy(shape = moved) }, EditorTool.Pointer, layer.id)
            assertAlike(live, capture())
        }
    }

    @Test
    fun aStrokeZoomedInLooksAsItWillOnLift() {
        zoomIn()
        for (style in listOf(blur, pixelate)) strokeKeepsItsLook(empty, style)
    }

    @Test
    fun aLayerDraggedZoomedInLooksAsItWillOnLift() {
        zoomIn()
        aDraggedLayerLooksAsItWillOnLift()
    }

    @Test
    fun aLayerDraggedZoomedInHasItsEdgeOnThePixels() {
        zoomIn()
        val area = RegionPrimitive.Ellipse(Point(350f, 450f), 80f, 60f, 20f)
        val style = RedactionStyle.Solid(0x205080)
        val (document, layer) = empty.addLayer(LayerShape.Region(listOf(RegionPart(CombineOp.Add, area)), style))
        val moved = layer.shape.translated(Point(20.3f, 14.6f))
        start(document, style, EditorTool.Pointer, CurrentLayer.Existing(layer.id), layer.id)
        val before = capture()
        editState.layers = listOf(LiveLayer(layer.id, moved))
        val live = capture()
        editState.layers = emptyList()
        finish(document.updateLayer(layer.id) { it.copy(shape = moved) }, EditorTool.Pointer, layer.id)
        val final = capture()
        assertTrue("the drag changed nothing", share(before, final) > CHANGED_SHARE)
        assertEquals("the share that changed on lift", 0f, share(live, final))
    }

    // At 5 times an edge between two pixels falls on the middle of a screen pixel, which may then go either way
    private fun zoomIn() = viewState.transformBy(Offset.Zero, Offset.Zero, zoomChange = 4.7f, rotationChange = 0f)

    /** Draws the same stroke, or erase for a null [style], into [document] with the finger down and as the recorded document, and compares the two. */
    private fun strokeKeepsItsLook(
        document: Document,
        style: RedactionStyle?,
        current: CurrentLayer = CurrentLayer.Pending(),
    ) {
        start(document, style, EditorTool.Brush, current)
        toolState.show(points, at = null)
        val live = capture()
        toolState.cancelStroke()
        finish(document.drawStroke(points, StrokeTool(brush, style), current)!!.document)
        val final = capture()
        assertAlike(live, final)
        images = EditorFixtures.images(document)
        state = ready(document, EditorTool.Hand)
        assertTrue("the stroke changed nothing", share(capture(), final) > CHANGED_SHARE)
    }

    private fun start(
        document: Document,
        style: RedactionStyle?,
        tool: EditorTool,
        current: CurrentLayer,
        selected: LayerId? = null,
    ) {
        val first = state == null
        images = EditorFixtures.images(document)
        state = ready(document, tool, style, (current as? CurrentLayer.Existing)?.id, selected)
        if (first) {
            compose.setContent {
                CensorkaTheme(darkTheme = false) {
                    EditorScreen(
                        state = state!!,
                        images = images,
                        comparing = false,
                        viewState = viewState,
                        actions = EditorActions(),
                        toolState = toolState,
                        editState = editState,
                        pixels = pixels ?: livePixels,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun finish(
        document: Document,
        tool: EditorTool = EditorTool.Hand,
        selected: LayerId? = null,
    ) {
        images = EditorFixtures.images(document)
        state = ready(document, tool, selected = selected)
    }

    private fun ready(
        document: Document,
        tool: EditorTool,
        style: RedactionStyle? = RedactionStyle.Solid(),
        current: LayerId? = null,
        selected: LayerId? = null,
    ): EditorUiState.Ready {
        val history = History.start(document)
        return if (selected == null) {
            EditorFixtures.ready(
                history,
                brush = brush,
                newLayerStyle = style ?: blur,
                magnifier = false,
                tool = tool,
                erasing = style == null,
                currentLayer = current,
            )
        } else {
            EditorFixtures.ready(
                history,
                brush = brush,
                newLayerStyle = style ?: blur,
                magnifier = false,
                tool = tool,
                selection = EditorFixtures.layerSelection(document, selected),
            )
        }
    }

    /** The canvas between the bars. */
    private fun capture(): IntArray {
        compose.waitForIdle()
        val screen = compose.onRoot().captureToImage().asAndroidBitmap()
        val height = screen.height / 2
        return IntArray(screen.width * height).also { screen.getPixels(it, 0, screen.width, 0, screen.height / 5, screen.width, height) }
    }

    private fun assertAlike(
        live: IntArray,
        final: IntArray,
        counts: (Int) -> Boolean = { true },
    ) {
        val differs = share(live, final, counts)
        assertTrue("${differs * 100}% of the canvas changed on lift", differs <= SAME_SHARE)
    }

    /** The share of the pixels that [counts] where [a] and [b] differ by more than [TOLERANCE] in a channel. */
    private fun share(
        a: IntArray,
        b: IntArray,
        counts: (Int) -> Boolean = { true },
    ): Float =
        a.indices.count { i -> counts(i) && (0..16 step 8).any { abs((a[i] shr it and 0xFF) - (b[i] shr it and 0xFF)) > TOLERANCE } } /
            a.size.toFloat()

    private fun line(
        y: Float,
        style: RedactionStyle,
        width: Float = 60f,
    ) = LayerShape.Stroke.single(listOf(Point(150f, y), Point(560f, y + 40f)), width, EndCaps.Round, style = style)

    private fun box(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        style: RedactionStyle,
    ) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(x, y), width, height))), style)

    private companion object {
        val brush = Brush(sizePercent = 12f)
        val blur = RedactionStyle.Blur(0.4f)
        val pixelate = RedactionStyle.Pixelate(0.4f)

        /** Across the receipt's lines, which a blur or a block of another size smears otherwise. */
        val points = listOf(Point(200f, 400f), Point(330f, 470f), Point(420f, 440f), Point(540f, 520f))

        const val TOLERANCE = 12
        const val SAME_SHARE = 0.002f
        const val CHANGED_SHARE = 0.01f
    }
}
