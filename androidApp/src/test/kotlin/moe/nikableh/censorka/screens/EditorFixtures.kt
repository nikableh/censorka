package moe.nikableh.censorka.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.BuiltInFont
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.CurrentLayer
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.PaintTarget
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.document.TextOutline
import moe.nikableh.censorka.domain.document.addPath
import moe.nikableh.censorka.domain.document.eraseRefusal
import moe.nikableh.censorka.domain.document.mergeRefusal
import moe.nikableh.censorka.domain.document.paintTarget
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.PageGrab
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.TransformControl
import moe.nikableh.censorka.domain.geometry.keepsRatio
import moe.nikableh.censorka.domain.geometry.placedImage
import moe.nikableh.censorka.domain.geometry.polygonRegion
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryMove
import moe.nikableh.censorka.domain.render.AddedImages
import moe.nikableh.censorka.domain.render.ImagePart
import moe.nikableh.censorka.domain.render.InMemorySourceRegionReader
import moe.nikableh.censorka.domain.render.LayerPictures
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.SourceSampler
import moe.nikableh.censorka.editor.CropSource
import moe.nikableh.censorka.editor.EditorImages
import moe.nikableh.censorka.editor.EditorPixels
import moe.nikableh.censorka.editor.EffectPatch
import moe.nikableh.censorka.editor.EyedropperReads
import moe.nikableh.censorka.editor.HeldLook
import moe.nikableh.censorka.editor.LivePatch
import moe.nikableh.censorka.editor.toHeldLook
import moe.nikableh.censorka.editor.toLivePatch
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.render.AndroidFonts
import moe.nikableh.censorka.render.AndroidMaskRasterizer
import moe.nikableh.censorka.render.AndroidTextPainter
import moe.nikableh.censorka.render.LiveSource
import moe.nikableh.censorka.render.flattened
import moe.nikableh.censorka.render.renderPreview
import moe.nikableh.censorka.render.resources
import moe.nikableh.censorka.ui.editor.CropState
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.FontListState
import moe.nikableh.censorka.ui.editor.LayerRow
import moe.nikableh.censorka.ui.editor.LayerSelection
import moe.nikableh.censorka.ui.editor.LayersPanelState
import moe.nikableh.censorka.ui.editor.PendingRow
import moe.nikableh.censorka.ui.editor.RulerState
import moe.nikableh.censorka.ui.editor.SelectionState
import moe.nikableh.censorka.ui.editor.StylePick
import moe.nikableh.censorka.ui.editor.StyleSheetState
import moe.nikableh.censorka.ui.editor.StyleTarget
import moe.nikableh.censorka.ui.editor.TextSheetState
import moe.nikableh.censorka.ui.editor.TextTab
import moe.nikableh.censorka.ui.editor.TransformMenu
import moe.nikableh.censorka.ui.editor.TypingState
import moe.nikableh.censorka.ui.editor.toHistoryState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The frames' sample photo, a receipt turned 30 degrees on a brown desk, drawn at twice the frames' 358 by 478, and
 * the documents the editor frames show over it. Layers go through the real renderer and mask rasterizer.
 */
object EditorFixtures {
    private const val SCALE = 2f
    val imageSize = ImageSize(716, 956)

    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined)
    private val renderer = RedactionRenderer(AndroidMaskRasterizer(), dispatchers)

    private val texts: AndroidTextPainter by lazy {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        AndroidTextPainter(AndroidFonts(resources, BuiltInFont::resources) { "" }, dispatchers)
    }

    /** The photo at full size, as the editor's source sampler reads it for smart fill. */
    private val sampler: SourceSampler by lazy {
        val bitmap = photo()
        val pixels = Pixels(bitmap.width, bitmap.height)
        bitmap.getPixels(pixels.argb, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        SourceSampler(InMemorySourceRegionReader(pixels), AndroidMaskRasterizer(), dispatchers, LayerPictures(addedImages, texts))
    }

    fun photo(): Bitmap {
        val bitmap = Bitmap.createBitmap(imageSize.width, imageSize.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(SCALE, SCALE)
        canvas.drawColor(0xFF776B5C.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFFB9B1A0.toInt()
        canvas.drawCircle(333f, 13f, 65f, paint)
        paint.color = 0xFFD8D2C4.toInt()
        canvas.drawCircle(333f, 13f, 53f, paint)
        canvas.save()
        canvas.rotate(-30f, PAPER_CENTRE_X, PAPER_CENTRE_Y)
        canvas.translate(PAPER_LEFT, PAPER_TOP)
        paint.color = 0xFFEDEBE3.toInt()
        canvas.drawRoundRect(RectF(0f, 0f, 220f, 290f), 3f, 3f, paint)
        paint.color = 0xFF2E2D2A.toInt()
        canvas.drawRect(22f, 24f, 114f, 37f, paint)
        paint.color = 0xFF3B3A36.toInt()
        listOf(84f, 106f, 128f, 164f).forEach { y -> canvas.drawRect(22f, y, 150f, y + 9f, paint) }
        paint.color = 0xFF1E1E1C.toInt()
        for (x in 22 until 142 step 5) canvas.drawRect(x.toFloat(), 200f, x + 2f, 250f, paint)
        paint.color = 0xFFB4574D.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        canvas.drawCircle(175f, 227f, 21.5f, paint)
        canvas.restore()
        return bitmap
    }

    /** A landscape for a shared image, so the start screen's sheet shows two images that differ. */
    fun landscape(): Bitmap {
        val bitmap = Bitmap.createBitmap(imageSize.width, imageSize.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(SCALE, SCALE)
        canvas.drawColor(0xFF8FA6B8.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFFF2E3B6.toInt()
        canvas.drawCircle(262f, 96f, 34f, paint)
        paint.color = 0xFF5C6E5A.toInt()
        canvas.drawOval(RectF(-120f, 300f, 480f, 700f), paint)
        paint.color = 0xFF465544.toInt()
        canvas.drawOval(RectF(-200f, 380f, 300f, 760f), paint)
        return bitmap
    }

    /** The image that is a layer in [imageLayer]. */
    fun picture(): Bitmap = Bitmap.createBitmap(landscape(), 120, 40, pictureSize.width, pictureSize.height)

    val pictureSize = ImageSize(480, 320)

    private val addedImages =
        object : AddedImages {
            private val pixels by lazy {
                Pixels(pictureSize.width, pictureSize.height).also { picture().getPixels(it.argb, 0, it.width, 0, 0, it.width, it.height) }
            }

            override suspend fun read(
                image: LayerShape.Image,
                area: PixelRect,
                halvings: Int,
                live: Boolean,
            ) = ImagePart(pixels, 0, 0, 1.0, 1.0)
        }

    /** [fourLines] and an image added over the middle of the photo at its own size, the image last. */
    val imageLayer: History by lazy {
        val history = fourLines
        val (document, layer) = history.document.addLayer(history.document.placedImage(ImageId("picture"), pictureSize))
        history.record(HistoryLabel.AddImage(layer.ref), document)
    }

    /** Two lines of outlined white letters over the receipt, above its strokes. */
    val textLayer: History by lazy {
        val history = fourLines
        val look = TextLook(rgb = 0xFFFFFF, outline = TextOutline(rgb = 0x000000, thickness = 12, on = true)).condensedBlack()
        val words = "Paid in full\nTwice"
        val size = 96f
        val box = texts.measure(words, look)
        val frame = RegionPrimitive.Rectangle(Point(imageSize.width / 2f, 300f), box.width * size, box.height * size)
        val (document, layer) = history.document.addLayer(LayerShape.Text(words, look, size, frame))
        history.record(HistoryLabel.AddText(layer.ref), document)
    }

    /** The letters of [textLayer], as its row draws them. */
    fun textPicture(): Bitmap {
        val text =
            textLayer.document.layers
                .last()
                .shape as LayerShape.Text
        val reach = text.reach
        val area = PixelRect(0, 0, reach.width.toInt(), reach.height.toInt())
        val pixels = runBlocking { texts.draw(text, area, reach.center.x - reach.width / 2, reach.center.y - reach.height / 2, 1f) }
        return Bitmap.createBitmap(pixels.argb, area.width, area.height, Bitmap.Config.ARGB_8888)
    }

    /** [textLayer]'s text in the Text sheet. */
    fun textSheet(
        tab: TextTab = TextTab.Font,
        fonts: FontListState? = null,
    ): TextSheetState {
        val text =
            textLayer.document.layers
                .last()
                .shape as LayerShape.Text
        return TextSheetState(
            text = text,
            tab = tab,
            sizePercent = text.size * 100f / minOf(imageSize.width, imageSize.height),
            traits = requireNotNull(texts.traits(text.look.font)),
            fonts = fonts,
        )
    }

    /** Frame 2: one black stroke across the receipt's first lines. */
    val idleHistory: History =
        History.start(Document(imageSize)).let { history ->
            val (doc, layer) =
                history.document.addLayer(
                    stroke(listOf(20f to 90f, 70f to 95f, 138f to 86f), width = 18f, round = true).withStyle(RedactionStyle.Solid()),
                )
            history.record(HistoryLabel.AddStroke(layer.ref), doc)
        }

    /** The multi-stroke draft's main frame: Stroke 1, then Stroke 2 painted with three strokes, the brush still in it. */
    val paintedHistory: History by lazy {
        var history = idleHistory
        val lines =
            listOf(108f, 130f, 166f).map { y ->
                stroke(listOf(22f to y + 3f, 90f to y + 6f, 150f to y + 2f), width = 12f, round = true)
            }
        val (started, layer) = history.document.addLayer(lines.first().withStyle(RedactionStyle.Solid()))
        history = history.record(HistoryLabel.AddStroke(layer.ref), started)
        for (line in lines.drop(1)) {
            history = history.record(HistoryLabel.AddToStroke(layer.ref), history.document.addPath(layer.id, line.paths.single()))
        }
        history
    }

    /** The layer [paintedHistory] paints into. */
    val paintedLayer: LayerId get() =
        paintedHistory.document.layers
            .last()
            .id

    /** [paintedHistory] with an erase through all three of its strokes. */
    val erasedHistory: History by lazy {
        val erase = stroke(listOf(84f to 100f, 88f to 178f), width = 30f, round = true).paths.single().copy(style = null)
        val document = paintedHistory.document
        paintedHistory.record(HistoryLabel.Erase(document.layer(paintedLayer)!!.ref), document.addPath(paintedLayer, erase))
    }

    /** A blurred stroke that runs into a blurred area, which is the top layer. */
    val touchingHistory: History by lazy {
        val style = RedactionStyle.Blur(0.7f)
        val line = stroke(listOf(22f to 88f, 60f to 91f, 100f to 88f, 160f to 90f), width = 16f, round = true)
        val (drawn, layer) = Document(imageSize).addLayer(line.withStyle(style))
        val (document, area) = drawn.addLayer(region(100f, 60f, 100f, 90f).withStyle(style))
        History
            .start(Document(imageSize))
            .record(HistoryLabel.AddStroke(layer.ref), drawn)
            .record(HistoryLabel.AddRegion(area.ref, (area.shape as LayerShape.Region).firstShape), document)
    }

    /** [touchingHistory] with the area merged into the stroke. */
    val mergedHistory: History by lazy {
        val area = touchingHistory.document.layers.last()
        val (document, layer) = touchingHistory.document.mergeDown(area.id)!!
        touchingHistory.record(HistoryLabel.MergeDown(area.ref, layer.ref), document)
    }

    /** Frame 31: seven steps with Stroke 2 current, the two after it undone. */
    val history31: History by lazy {
        var history = History.start(Document(imageSize))
        val crop = ImageTransform(straightenDegrees = 2f, aspect = AspectPreset.FourThree, crop = cropFourThree())
        var doc = history.document.copy(transform = crop)
        history = history.record(HistoryLabel.Crop, doc)
        val (d1, s1) = doc.addLayer(line(80f, 124f).withStyle(RedactionStyle.Solid()))
        history = history.record(HistoryLabel.AddStroke(s1.ref), d1)
        val (d2, r1) = d1.addLayer(region(16f, 194f, 132f, 74f).withStyle(RedactionStyle.SmartFill))
        history = history.record(HistoryLabel.AddRegion(r1.ref, r1.shape.let { (it as LayerShape.Region).firstShape }), d2)
        val (d3, s2) = d2.addLayer(line(102f, 156f).withStyle(RedactionStyle.Solid()))
        history = history.record(HistoryLabel.AddStroke(s2.ref), d3)
        val (d4, s3) = d3.addLayer(line(124f, 112f).withStyle(RedactionStyle.Solid()))
        history = history.record(HistoryLabel.AddStroke(s3.ref), d4)
        // Frame 31 deletes a Stroke 4 that its list never shows being drawn
        val deleted = LayerRef(LayerKind.Stroke, number = 4, name = null)
        history = history.record(HistoryLabel.DeleteLayers(listOf(deleted)), d4.copy(nextStrokeNumber = 5))
        history.jumpTo(5)
    }

    /** Frames 17 and 36: three lines and the smart fill region. */
    val fourLayers: History by lazy {
        var history = History.start(Document(imageSize))
        var doc = history.document
        listOf(line(80f, 124f), line(102f, 156f), line(124f, 112f)).forEach { shape ->
            val (next, layer) = doc.addLayer(shape.withStyle(RedactionStyle.Solid()))
            history = history.record(HistoryLabel.AddStroke(layer.ref), next)
            doc = next
        }
        val (next, region) = doc.addLayer(region(16f, 194f, 132f, 74f).withStyle(RedactionStyle.SmartFill))
        history.record(HistoryLabel.AddRegion(region.ref, (region.shape as LayerShape.Region).firstShape), next)
    }

    /** Frame 15's thumbnail: three lines on the receipt. */
    val restoreDocument: Document by lazy {
        listOf(line(80f, 124f), line(102f, 156f), line(124f, 112f)).fold(Document(imageSize)) { doc, shape ->
            doc.addLayer(shape.withStyle(RedactionStyle.Solid())).first
        }
    }

    /** With [corners] crop also gets the flat page they mark, which crop shows once the Corners step is done. */
    fun images(
        document: Document,
        corners: PageCorners? = null,
    ): EditorImages {
        val preview = runBlocking { renderer.renderPreview(document, photo(), sampler, Dispatchers.Unconfined) }
        val redacted = preview.redacted.asImageBitmap()
        // With no transform the preview is already in the source frame that crop draws
        return EditorImages(
            preview.original.asImageBitmap(),
            redacted,
            document,
            cropSource =
                if (document.transform.isIdentity) {
                    CropSource(
                        redacted,
                        corners?.let { flatPage(document, it) },
                        corners,
                    )
                } else {
                    null
                },
        )
    }

    private fun flatPage(
        document: Document,
        corners: PageCorners,
    ) = runBlocking {
        renderer.renderPreview(document.withCorners(corners), photo().flattened(imageSize, corners), sampler, Dispatchers.Unconfined)
    }.redacted.asImageBitmap()

    fun thumbnail(document: Document) =
        runBlocking {
            renderer.renderPreview(document, photo(), sampler, Dispatchers.Unconfined)
        }.redacted.asImageBitmap()

    /** Frame 34: the receipt's two top lines under black lines. */
    val twoLines: History by lazy {
        var history = History.start(Document(imageSize))
        var doc = history.document
        listOf(line(80f, 124f, height = 17f), line(102f, 156f, height = 17f)).forEach { shape ->
            val (next, layer) = doc.addLayer(shape.withStyle(RedactionStyle.Solid()))
            history = history.record(HistoryLabel.AddStroke(layer.ref), next)
            doc = next
        }
        history
    }

    val empty: History = History.start(Document(imageSize))

    /** Frames 7 and 18: the receipt's top three lines under 17 high lines. */
    val threeLines: History by lazy {
        var history = History.start(Document(imageSize))
        var doc = history.document
        listOf(line(80f, 124f, height = 17f), line(102f, 156f, height = 17f), line(124f, 112f, height = 17f)).forEach { shape ->
            val (next, layer) = doc.addLayer(shape.withStyle(RedactionStyle.Solid()))
            history = history.record(HistoryLabel.AddStroke(layer.ref), next)
            doc = next
        }
        history
    }

    /** A point on the receipt in the frames' paper coordinates, in source pixels. */
    fun paper(
        x: Float,
        y: Float,
    ): Point = paperToImage(x, y)

    /** What the eyedropper and a finger see: the real renderer over the full size photo. */
    fun pixels(document: Document): EditorPixels =
        object : EditorPixels {
            override fun eyedropperReads(): EyedropperReads = EyedropperReads { rect -> renderer.renderRegion(document, sampler, rect) }

            override suspend fun brushPatch(
                redacted: ImageBitmap,
                style: RedactionStyle,
                reference: Float,
                previewScale: Float,
                area: PixelRect,
                screenStep: Float,
            ): EffectPatch? = null

            override suspend fun livePatch(
                from: Document,
                to: Document,
                visible: PixelRect,
                screenScale: Float,
            ): LivePatch? {
                val bitmap = photo()
                val size = PixelRect(0, 0, bitmap.width, bitmap.height)
                return renderer.renderChange(from, to, LiveSource(bitmap, 1f), size, sampler)?.toLivePatch(to.imageSize)
            }

            override suspend fun heldLook(
                images: EditorImages,
                to: Document,
                held: LayerId,
                visible: PixelRect,
                screenScale: Float,
                kept: HeldLook?,
            ): HeldLook? {
                val bitmap = photo()
                val size = PixelRect(0, 0, bitmap.width, bitmap.height)
                return renderer
                    .renderHeld(images.document, to, held, LiveSource(bitmap, 1f), size, sampler, kept?.render)
                    ?.toHeldLook(images, to, held, kept)
            }
        }

    /** The style sheet on [style] and [brush] for [target], as the editor builds it. */
    fun newLayersSheet(
        style: RedactionStyle,
        brush: Brush = Brush(),
        target: StyleTarget = StyleTarget.Brush,
    ) = StyleSheetState(style, brush, target)

    fun ready(
        history: History,
        sheet: EditorSheet? = null,
        dialog: EditorDialog? = null,
        brush: Brush = Brush(),
        newLayerStyle: RedactionStyle = RedactionStyle.Solid(),
        styleSheet: StyleSheetState? = null,
        recentColours: List<Int> = emptyList(),
        pick: StylePick? = null,
        ruler: RulerState = RulerState(),
        magnifier: Boolean = true,
        tool: EditorTool = EditorTool.Brush,
        erasing: Boolean = false,
        selection: SelectionState = SelectionState(),
        currentLayer: LayerId? = selection.layer?.id,
        layersPanel: LayersPanelState = layersPanel(history.document, currentLayer = currentLayer),
        crop: CropState? = null,
        historyMove: HistoryMove? = null,
        textSheet: TextSheetState? = null,
        typing: TypingState? = null,
    ) = EditorUiState.Ready(
        document = history.document,
        current = current(currentLayer),
        draw =
            when {
                erasing -> history.document.eraseRefusal(current(currentLayer))
                ruler.isOn -> null
                else -> (history.document.paintTarget(current(currentLayer)) as? PaintTarget.Refused)?.reason
            }?.let(Availability::Unavailable) ?: Availability.Available,
        newLayer = if (currentLayer == null) Availability.Unavailable(UnavailableReason.LayerStillEmpty) else Availability.Available,
        files = DraftFiles("/draft"),
        brush = brush,
        newLayerStyle = newLayerStyle,
        styleSheet = styleSheet,
        recentColours = recentColours,
        pick = pick,
        ruler = ruler,
        magnifier = magnifier,
        tool = tool,
        erasing = erasing,
        selection = selection,
        layersPanel = layersPanel,
        history = history.toHistoryState(),
        sheet = sheet,
        dialog = dialog,
        crop = crop,
        historyMove = historyMove,
        textSheet = textSheet,
        typing = typing,
    )

    private fun current(id: LayerId?): CurrentLayer = id?.let { CurrentLayer.Existing(it) } ?: CurrentLayer.Pending()

    private fun pendingRef(document: Document) = LayerRef(LayerKind.Stroke, document.nextStrokeNumber, null)

    /**
     * Frame 11's panel: rows top first, a locked row refusing delete, as the ViewModel builds it. With no [currentLayer],
     * the current layer is a new empty one on top.
     */
    fun layersPanel(
        document: Document,
        checked: Set<LayerId> = emptySet(),
        currentLayer: LayerId? = null,
    ) = LayersPanelState(
        rows =
            document.layers.reversed().map { layer ->
                val edit = if (layer.locked) Availability.Unavailable(UnavailableReason.LayerLocked) else Availability.Available
                LayerRow(layer, delete = edit, current = layer.id == currentLayer)
            },
        checked = checked,
        delete = if (document.layers.isEmpty()) Availability.Unavailable(UnavailableReason.NoLayersToDelete) else Availability.Available,
        merge = document.mergeRefusal(current(currentLayer))?.let { Availability.Unavailable(it) } ?: Availability.Available,
        pending = if (currentLayer == null) PendingRow(pendingRef(document), 0) else null,
    )

    /**
     * Frames 10 and 19: the layer [id] selected on the image, with [corners] after a second tap on a polygon and the
     * [transform] menu open or not. Its sides are [linked] as the layer starts out, or as the chain says.
     */
    fun layerSelection(
        document: Document,
        id: LayerId,
        transform: TransformMenu? = null,
        locks: Set<TransformControl> = emptySet(),
        corners: Boolean = false,
        markedCorner: Int? = null,
        linked: Boolean = document.layer(id)?.shape?.keepsRatio() != false,
    ): SelectionState {
        val layer = document.layer(id)
        val edit = if (layer?.locked == true) Availability.Unavailable(UnavailableReason.LayerLocked) else Availability.Available
        return SelectionState(
            layer =
                LayerSelection(
                    id = id,
                    edit = edit,
                    delete = edit,
                    locks = locks,
                    linked = linked,
                    transform = transform?.copy(tabs = TransformMenu.tabsFor(linked)),
                    corners = corners,
                    markedCorner = markedCorner,
                    removeCorner =
                        if (markedCorner != null) Availability.Available else Availability.Unavailable(UnavailableReason.NoCornerMarked),
                    restyle = edit.takeIf { layer?.shape is LayerShape.Region },
                    layer = layer,
                ),
        )
    }

    /** Frame 12: the receipt straightened 2.5 degrees anticlockwise under a frame inset from the edges. */
    val crop: CropState by lazy {
        CropState(CropEdit(imageSize, straightenDegrees = -2.5f, frame = Rect(60f, 80f, 656f, 876f)))
    }

    /** Frame 12b: 4:3 picked on the portrait receipt, so the frame and the chip lie portrait and read 3:4. */
    val cropTurned: CropState by lazy {
        CropState(CropEdit(imageSize).withAspect(AspectPreset.FourThree))
    }

    /** The receipt's own corners in the photo. */
    val receipt: PageCorners by lazy {
        val (a, b, c, d) =
            listOf(0f to 0f, PAPER_WIDTH to 0f, PAPER_WIDTH to PAPER_HEIGHT, 0f to PAPER_HEIGHT).map { (x, y) ->
                paper(x, y).let { Point(it.x.roundToInt().toFloat(), it.y.roundToInt().toFloat()) }
            }
        PageCorners(a, b, c, d)
    }

    /** Frame 12d before the drag: three corners on the receipt and the top left one still off it. */
    val cropCorners: CropState by lazy {
        CropState(CropEdit(imageSize), placing = receipt.dragged(PageGrab.TopLeft, Point(-40f, -60f), imageSize))
    }

    /** Frame 12e: the receipt alone, flat. */
    val cropFlat: CropState by lazy { CropState(CropEdit(imageSize).withCorners(receipt)) }

    /** Frames 8 and 9: the receipt's four lines under 17 high lines. */
    val fourLines: History by lazy { lines(17f) }

    /**
     * Frames 10, 11, 19, 20 and 39: four 24 px lines and the smart fill region. Stroke 2 is hidden and Stroke 1 locked,
     * as frame 11 lists them.
     */
    val fiveLayers: History by lazy {
        var history = lines(12f)
        val (next, region) = history.document.addLayer(region(16f, 194f, 132f, 74f).withStyle(RedactionStyle.SmartFill))
        history = history.record(HistoryLabel.AddRegion(region.ref, (region.shape as LayerShape.Region).firstShape), next)
        val layers = history.document.layers
        val doc =
            history.document
                .updateLayer(layers[1].id) { it.copy(hidden = true) }
                .updateLayer(layers[0].id) { it.copy(locked = true) }
        history.record(HistoryLabel.SetHidden(listOf(layers[1].ref), hidden = true), doc)
    }

    /** [circleLayer] after Change style turned the circle to blur. */
    val styledLayer: History by lazy {
        val circle = circleLayer.document.layers.last()
        val blurred = circleLayer.document.updateLayer(circle.id) { it.copy(shape = it.shape.withStyle(RedactionStyle.Blur())) }
        circleLayer.record(HistoryLabel.ChangeStyle(circle.ref), blurred)
    }

    /** Four lines and a circle drawn with Circle over the receipt's stamp, the circle last. */
    val circleLayer: History by lazy {
        val history = lines(17f)
        val circle =
            LayerShape.Region(
                listOf(
                    RegionPart(
                        CombineOp.Add,
                        RegionPrimitive.Ellipse(paperToImage(96f, 240f), 70f * SCALE, 70f * SCALE, -30f, square = true),
                    ),
                ),
            )
        val (next, layer) = history.document.addLayer(circle.withStyle(RedactionStyle.Solid()))
        history.record(HistoryLabel.AddRegion(layer.ref, SelectionShape.Ellipse, square = true), next)
    }

    /** Four lines and a polygon over the receipt's address block, the polygon last. Its last side is short. */
    val polygonLayer: History by lazy {
        val history = lines(17f)
        val corners = listOf(16f to 196f, 150f to 190f, 156f to 262f, 70f to 278f, 60f to 270f).map { (x, y) -> paperToImage(x, y) }
        val (next, layer) = history.document.addLayer(polygonRegion(corners, RedactionStyle.Solid()))
        history.record(HistoryLabel.AddRegion(layer.ref, SelectionShape.Polygon), next)
    }

    private fun lines(height: Float): History {
        var history = History.start(Document(imageSize))
        var doc = history.document
        listOf(80f to 124f, 102f to 156f, 124f to 112f, 160f to 124f).forEach { (top, width) ->
            val (next, layer) = doc.addLayer(line(top, width, height).withStyle(RedactionStyle.Solid()))
            history = history.record(HistoryLabel.AddStroke(layer.ref), next)
            doc = next
        }
        return history
    }

    // Inset so the straightened image covers the whole crop, as the crop tool would keep it
    private fun cropFourThree(): Rect {
        val inset = 40f
        val width = imageSize.width - 2 * inset
        return Rect(inset, inset, inset + width, inset + width * 4f / 3f)
    }

    private fun stroke(
        points: List<Pair<Float, Float>>,
        width: Float,
        round: Boolean,
    ) = LayerShape.Stroke.single(
        points = points.map { (x, y) -> paperToImage(x, y) },
        width = width * SCALE,
        caps = if (round) EndCaps.Round else EndCaps.Flat,
    )

    /** A 12 high (24 image pixels) black line along the ruler on the receipt from x 16, as frames 31 and 36 draw them. */
    private fun line(
        top: Float,
        width: Float,
        height: Float = 12f,
    ): LayerShape.Stroke {
        // Flat caps reach half the width past the points
        val ends = listOf(16f + height / 2 to top + 8.5f, 16f + width - height / 2 to top + 8.5f)
        val drawn = stroke(ends, width = height, round = false)
        return drawn.copy(paths = drawn.paths.map { it.copy(stampDegrees = -30f) })
    }

    private fun region(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
    ) = LayerShape.Region(
        listOf(
            RegionPart(
                CombineOp.Add,
                RegionPrimitive.Rectangle(
                    center = paperToImage(left + width / 2, top + height / 2),
                    width = width * SCALE,
                    height = height * SCALE,
                    rotationDegrees = -30f,
                ),
            ),
        ),
    )

    private fun paperToImage(
        x: Float,
        y: Float,
    ): Point {
        val radians = -30.0 * PI / 180.0
        val dx = x - PAPER_WIDTH / 2
        val dy = y - PAPER_HEIGHT / 2
        val rx = dx * cos(radians) - dy * sin(radians)
        val ry = dx * sin(radians) + dy * cos(radians)
        return Point(((PAPER_CENTRE_X + rx) * SCALE).toFloat(), ((PAPER_CENTRE_Y + ry) * SCALE).toFloat())
    }

    private const val PAPER_LEFT = 69f
    private const val PAPER_TOP = 87f
    private const val PAPER_WIDTH = 220f
    private const val PAPER_HEIGHT = 290f
    private const val PAPER_CENTRE_X = PAPER_LEFT + PAPER_WIDTH / 2
    private const val PAPER_CENTRE_Y = PAPER_TOP + PAPER_HEIGHT / 2
}
