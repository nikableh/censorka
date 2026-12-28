package moe.nikableh.censorka.data.draft

import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.MergedPart
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.document.TextAlignment
import moe.nikableh.censorka.domain.document.TextBackground
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.document.TextOutline
import moe.nikableh.censorka.domain.document.TextShadow
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.Resize
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.Stretch
import moe.nikableh.censorka.domain.geometry.strokeOf
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryStep

/** The Draft that fixtures/draft/draft.json holds, written out by hand so it does not lean on the encoder. */
object DraftFixtures {
    private val size = ImageSize(1200, 900)

    private val brushPoints =
        listOf(
            Point(100f, 200f),
            Point(110f, 204f),
            Point(121f, 207.5f),
            Point(133f, 209f),
            Point(146f, 210f),
            Point(160f, 209.5f),
            Point(175f, 207f),
            Point(191f, 203f),
        )

    private val stroke1 =
        Layer(
            id = LayerId(1),
            number = 1,
            shape = (LayerShape.Stroke.single(brushPoints, 24f, EndCaps.Round)).withStyle(RedactionStyle.Solid(0x3366CC)),
        )
    private val stroke1Named = stroke1.copy(name = "Card number")

    private val stroke2 =
        Layer(
            id = LayerId(2),
            number = 2,
            shape =
                (
                    LayerShape.Stroke.single(
                        listOf(Point(300f, 700f), Point(700f, 700f)),
                        12f,
                        EndCaps.Flat,
                    )
                ).withStyle(RedactionStyle.Blur(0.5f)),
        )
    private val stroke2Locked = stroke2.copy(locked = true)
    private val stroke2Moved =
        stroke2Locked.copy(
            shape =
                LayerShape.Stroke.single(
                    listOf(Point(320f, 690f), Point(720f, 690f)),
                    12f,
                    EndCaps.Flat,
                    style = RedactionStyle.Blur(0.5f),
                ),
        )

    private val regionShape =
        LayerShape.Region(
            listOf(
                RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(600f, 450f), 200f, 100f, 15f)),
                RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(620f, 450f), 80f, 40f, -30f)),
            ),
        )

    private val stroke3 =
        Layer(
            id = LayerId(7),
            number = 3,
            shape =
                (
                    LayerShape.Stroke.single(
                        listOf(Point(100f, 800f), Point(400f, 800f)),
                        12f,
                        EndCaps.Round,
                    )
                ).withStyle(RedactionStyle.Solid()),
        )

    // A second stroke painted into stroke 3. Its first path, which both revisions hold, is stored once
    private val stroke3Painted =
        stroke3.copy(
            shape =
                strokeOf(listOf(listOf(Point(100f, 800f), Point(400f, 800f)), listOf(Point(100f, 850f), Point(400f, 850f))), 12f),
        )

    private val stroke3Erased =
        stroke3Painted.copy(
            shape =
                LayerShape.Stroke(
                    (stroke3Painted.shape as LayerShape.Stroke).paths +
                        StrokePath(
                            listOf(Point(200f, 780f), Point(200f, 870f)),
                            30f,
                            EndCaps.Round,
                            style = null,
                            stretch = Stretch(1.5f, 90f),
                        ),
                ),
        )

    private val region1 = Layer(id = LayerId(3), number = 1, shape = regionShape.withStyle(RedactionStyle.Pixelate(0.25f)))
    private val region1Faded = region1.copy(previewOpacity = 0.5f)
    private val region4 = region1Faded.copy(id = LayerId(6), number = 4)

    private val region2 =
        Layer(
            id = LayerId(4),
            number = 2,
            shape =
                LayerShape.Region(
                    listOf(
                        RegionPart(
                            CombineOp.Add,
                            RegionPrimitive.Lasso(
                                listOf(Point(900f, 100f), Point(980f, 120f), Point(1010f, 200f), Point(950f, 260f), Point(880f, 190f)),
                            ),
                        ),
                    ),
                    RedactionStyle.SmartFill,
                ),
        )
    private val region2Hidden = region2.copy(hidden = true)

    private fun polygon(vararg points: Point) =
        LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Polygon(points.toList()))))

    private val region3 =
        Layer(
            id = LayerId(5),
            number = 3,
            shape = (polygon(Point(100f, 700f), Point(260f, 700f), Point(260f, 820f), Point(100f, 820f))).withStyle(RedactionStyle.Solid()),
        )
    private val region3Resized =
        region3.copy(shape = polygon(Point(90f, 690f), Point(270f, 690f), Point(270f, 830f), Point(90f, 830f)))

    private val cropped =
        ImageTransform(
            quarterTurns = 1,
            flipHorizontal = true,
            straightenDegrees = 2.5f,
            crop = Rect(50f, 40f, 850f, 640f),
            aspect = AspectPreset.FourThree,
        )

    private fun stroke(number: Int) = LayerRef(LayerKind.Stroke, number, null)

    private fun region(number: Int) = LayerRef(LayerKind.Region, number, null)

    private fun step(
        label: HistoryLabel,
        layers: List<Layer>,
        counters: Triple<Long, Int, Int>,
        transform: ImageTransform = ImageTransform(),
        corners: PageCorners? = null,
        nextImageNumber: Int = 1,
        nextTextNumber: Int = 1,
    ) = HistoryStep(
        label,
        Document(size, transform, layers, counters.first, counters.second, counters.third, nextImageNumber, nextTextNumber, corners),
    )

    /** The image whose file the draft needs. */
    val imageId = ImageId("0b6f3c52-7d4e-4f0a-9c61-2a8e5d1f7b90")
    private val text1 =
        Layer(
            LayerId(9),
            number = 1,
            shape =
                LayerShape.Text(
                    words = "Top \u0442\u0435\u043a\u0441\u0442",
                    look = TextLook(),
                    size = 45f,
                    frame = RegionPrimitive.Rectangle(Point(600f, 100f), 300f, 56.25f),
                ),
        )

    private val text1Retyped =
        text1.copy(
            shape =
                LayerShape.Text(
                    words = "Two\nlines",
                    look =
                        TextLook(
                            font = TextFont.Phone("Noto Serif"),
                            weight = 700,
                            width = 75,
                            italic = true,
                            underline = true,
                            strikethrough = true,
                            capitals = true,
                            alignment = TextAlignment.Right,
                            letterSpacing = 5,
                            lineSpacing = 1.5f,
                            rgb = 0xFFFFFF,
                            opacity = 80,
                            outline = TextOutline(rgb = 0x101010, thickness = 12, on = true),
                            shadow = TextShadow(rgb = 0x202020, blur = 20, distance = 4, angle = 90, on = true),
                            background = TextBackground(rgb = 0x303030, padding = 40, roundness = 50, on = true),
                        ),
                    size = 45f,
                    frame = RegionPrimitive.Rectangle(Point(600f, 130f), 160f, 147f, rotationDegrees = -90f),
                    flipped = true,
                    stretch = 1.25f,
                ),
        )

    private val image1 =
        Layer(
            id = LayerId(8),
            number = 1,
            shape =
                LayerShape.Image(
                    id = imageId,
                    size = ImageSize(640, 480),
                    frame = RegionPrimitive.Rectangle(Point(600f, 450f), 320f, 240f, 90f),
                    flipped = true,
                ),
        )

    private val stroke2Turned =
        stroke2Moved.copy(
            shape = LayerShape.Stroke((stroke2Moved.shape as LayerShape.Stroke).paths.map { it.copy(stampDegrees = 30f) }),
        )

    private val region3Reshaped =
        region3.copy(shape = polygon(Point(90f, 690f), Point(180f, 660f), Point(270f, 690f), Point(270f, 830f), Point(90f, 830f)))

    private val text1Restyled =
        text1Retyped.copy(
            shape = (text1Retyped.shape as LayerShape.Text).let { it.copy(look = it.look.copy(font = TextFont.Added("Comic Neue"))) },
        )

    // Stroke 3 merged into region 3, which makes it a stroke
    private val stroke4 =
        region3Reshaped.copy(
            number = 4,
            shape = LayerShape.Stroke(emptyList(), listOf(MergedPart(region3Reshaped.shape), MergedPart(stroke3Erased.shape))),
        )

    private val turnedPage = ImageTransform(quarterTurns = 1, flipHorizontal = true)
    private val page = PageCorners(Point(100f, 80f), Point(1100f, 40f), Point(1150f, 860f), Point(60f, 800f))

    val draft: Draft =
        Draft(
            source = SourceInfo("image/jpeg", takenHere = true),
            history =
                History(
                    steps =
                        listOf(
                            step(HistoryLabel.Opened, emptyList(), Triple(1, 1, 1)),
                            step(HistoryLabel.AddStroke(stroke(1)), listOf(stroke1), Triple(2, 2, 1)),
                            step(HistoryLabel.AddStroke(stroke(2)), listOf(stroke1, stroke2), Triple(3, 3, 1)),
                            step(
                                HistoryLabel.AddRegion(region(1), SelectionShape.Rectangle),
                                listOf(stroke1, stroke2, region1),
                                Triple(4, 3, 2),
                            ),
                            step(
                                HistoryLabel.AddRegion(region(2), SelectionShape.Lasso),
                                listOf(stroke1, stroke2, region1, region2),
                                Triple(5, 3, 3),
                            ),
                            step(
                                HistoryLabel.AddRegion(region(3), SelectionShape.Polygon),
                                listOf(stroke1, stroke2, region1, region2, region3),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.Rename(stroke(1), "Card number"),
                                listOf(stroke1Named, stroke2, region1, region2, region3),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.SetHidden(listOf(region(2)), true),
                                listOf(stroke1Named, stroke2, region1, region2Hidden, region3),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.SetLocked(stroke(2), true),
                                listOf(stroke1Named, stroke2Locked, region1, region2Hidden, region3),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.PreviewOpacity(region(1), 0.5f),
                                listOf(stroke1Named, stroke2Locked, region1Faded, region2Hidden, region3),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.Move(listOf(stroke(2))),
                                listOf(stroke1Named, stroke2Moved, region1Faded, region2Hidden, region3),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.Resize(region(3)),
                                listOf(stroke1Named, stroke2Moved, region1Faded, region2Hidden, region3Resized),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.Reorder(region(2)),
                                listOf(region2Hidden, stroke1Named, stroke2Moved, region1Faded, region3Resized),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.Duplicate(region(1), region(4)),
                                listOf(region2Hidden, stroke1Named, stroke2Moved, region1Faded, region4, region3Resized),
                                Triple(7, 3, 5),
                            ),
                            step(
                                HistoryLabel.Crop,
                                listOf(region2Hidden, stroke1Named, stroke2Moved, region1Faded, region4, region3Resized),
                                Triple(7, 3, 5),
                                cropped,
                            ),
                            step(
                                HistoryLabel.DeleteLayers(listOf(region(4), LayerRef(LayerKind.Stroke, 1, "Card number"))),
                                listOf(region2Hidden, stroke2Moved, region1Faded, region3Resized),
                                Triple(7, 3, 5),
                                cropped,
                            ),
                            step(
                                HistoryLabel.ShowHiddenLayers(1),
                                listOf(region2, stroke2Moved, region1Faded, region3Resized),
                                Triple(7, 3, 5),
                                cropped,
                            ),
                            step(
                                HistoryLabel.AddStroke(stroke(3)),
                                listOf(region2, stroke2Moved, region1Faded, region3Resized, stroke3),
                                Triple(8, 4, 5),
                                cropped,
                            ),
                            step(
                                HistoryLabel.AddToStroke(stroke(3)),
                                listOf(region2, stroke2Moved, region1Faded, region3Resized, stroke3Painted),
                                Triple(8, 4, 5),
                                cropped,
                            ),
                            step(
                                HistoryLabel.Erase(stroke(3)),
                                listOf(region2, stroke2Moved, region1Faded, region3Resized, stroke3Erased),
                                Triple(8, 4, 5),
                                cropped,
                            ),
                            step(
                                HistoryLabel.Crop,
                                listOf(region2, stroke2Moved, region1Faded, region3Resized, stroke3Erased),
                                Triple(8, 4, 5),
                                turnedPage,
                                page,
                            ),
                            step(
                                HistoryLabel.AddImage(image1.ref),
                                listOf(region2, stroke2Moved, region1Faded, region3Resized, stroke3Erased, image1),
                                Triple(9, 4, 5),
                                turnedPage,
                                page,
                                nextImageNumber = 2,
                            ),
                            step(
                                HistoryLabel.AddText(text1.ref),
                                listOf(region2, stroke2Moved, region1Faded, region3Resized, stroke3Erased, image1, text1),
                                Triple(10, 4, 5),
                                turnedPage,
                                page,
                                nextImageNumber = 2,
                                nextTextNumber = 2,
                            ),
                            step(
                                HistoryLabel.EditText(text1.ref),
                                listOf(region2, stroke2Moved, region1Faded, region3Resized, stroke3Erased, image1, text1Retyped),
                                Triple(10, 4, 5),
                                turnedPage,
                                page,
                                nextImageNumber = 2,
                                nextTextNumber = 2,
                            ),
                            step(
                                HistoryLabel.Rotate(stroke(2), 30f),
                                listOf(region2, stroke2Turned, region1Faded, region3Resized, stroke3Erased, image1, text1Retyped),
                                Triple(10, 4, 5),
                                turnedPage,
                                page,
                                nextImageNumber = 2,
                                nextTextNumber = 2,
                            ),
                            step(
                                HistoryLabel.Transform(stroke(2), -30f),
                                listOf(region2, stroke2Moved, region1Faded, region3Resized, stroke3Erased, image1, text1Retyped),
                                Triple(10, 4, 5),
                                turnedPage,
                                page,
                                nextImageNumber = 2,
                                nextTextNumber = 2,
                            ),
                            step(
                                HistoryLabel.Reshape(region(3)),
                                listOf(region2, stroke2Moved, region1Faded, region3Reshaped, stroke3Erased, image1, text1Retyped),
                                Triple(10, 4, 5),
                                turnedPage,
                                page,
                                nextImageNumber = 2,
                                nextTextNumber = 2,
                            ),
                            step(
                                HistoryLabel.ChangeStyle(text1.ref),
                                listOf(region2, stroke2Moved, region1Faded, region3Reshaped, stroke3Erased, image1, text1Restyled),
                                Triple(10, 4, 5),
                                turnedPage,
                                page,
                                nextImageNumber = 2,
                                nextTextNumber = 2,
                            ),
                            step(
                                HistoryLabel.MergeDown(stroke(3), stroke(4)),
                                listOf(region2, stroke2Moved, region1Faded, stroke4, image1, text1Restyled),
                                Triple(10, 5, 5),
                                turnedPage,
                                page,
                                nextImageNumber = 2,
                                nextTextNumber = 2,
                            ),
                        ),
                    current = 14,
                ),
            export = ExportChoices(ExportFormat.Webp, 75, keepMetadata = true, Resize.Exact(ImageSize(640, 300)), maxKilobytes = 500),
        )
}
