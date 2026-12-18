package moe.nikableh.censorka.data.draft

import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryStep

/** The Draft that fixtures/draft-v1/draft.json holds, written out by hand so it does not lean on the encoder. */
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
            shape = LayerShape.Stroke(brushPoints, 24f, EndCaps.Round),
            style = RedactionStyle.Solid(0x3366CC),
        )
    private val stroke1Named = stroke1.copy(name = "Card number")

    private val stroke2 =
        Layer(
            id = LayerId(2),
            number = 2,
            shape = LayerShape.Stroke(listOf(Point(300f, 700f), Point(700f, 700f)), 12f, EndCaps.Flat),
            style = RedactionStyle.Blur(0.5f),
        )
    private val stroke2Locked = stroke2.copy(locked = true)
    private val stroke2Moved =
        stroke2Locked.copy(
            shape = LayerShape.Stroke(listOf(Point(320f, 690f), Point(720f, 690f)), 12f, EndCaps.Flat),
        )

    private val regionShape =
        LayerShape.Region(
            listOf(
                RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(600f, 450f), 200f, 100f, 15f)),
                RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(620f, 450f), 80f, 40f, -30f)),
            ),
        )
    private val region1 = Layer(id = LayerId(3), number = 1, shape = regionShape, style = RedactionStyle.Pixelate(0.25f))
    private val region1Blur = region1.copy(style = RedactionStyle.Blur(0.75f))
    private val region1Faded = region1Blur.copy(previewOpacity = 0.5f)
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
                ),
            style = RedactionStyle.SmartFill,
        )
    private val region2Hidden = region2.copy(hidden = true)

    private fun polygon(vararg points: Point) =
        LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Polygon(points.toList()))))

    private val region3 =
        Layer(
            id = LayerId(5),
            number = 3,
            shape = polygon(Point(100f, 700f), Point(260f, 700f), Point(260f, 820f), Point(100f, 820f)),
            style = RedactionStyle.Solid(),
            inReview = true,
        )
    private val region3Reviewed = region3.copy(inReview = false)
    private val region3Resized =
        region3Reviewed.copy(shape = polygon(Point(90f, 690f), Point(270f, 690f), Point(270f, 830f), Point(90f, 830f)))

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
        selection: List<RegionPart> = emptyList(),
    ) = HistoryStep(
        label,
        Document(size, transform, layers, counters.first, counters.second, counters.third),
        selection,
    )

    val v1: Draft =
        Draft(
            source = SourceInfo("image/jpeg"),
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
                                HistoryLabel.ApplyTemplate("Receipt header", 1),
                                listOf(stroke1, stroke2, region1, region2, region3),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.ReviewTemplateLayers(1),
                                listOf(stroke1, stroke2, region1, region2, region3Reviewed),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.Rename(stroke(1), "Card number"),
                                listOf(stroke1Named, stroke2, region1, region2, region3Reviewed),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.ChangeStyle(region(1), StyleKind.Pixelate, StyleKind.Blur),
                                listOf(stroke1Named, stroke2, region1Blur, region2, region3Reviewed),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.SetHidden(region(2), true),
                                listOf(stroke1Named, stroke2, region1Blur, region2Hidden, region3Reviewed),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.SetLocked(stroke(2), true),
                                listOf(stroke1Named, stroke2Locked, region1Blur, region2Hidden, region3Reviewed),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.PreviewOpacity(region(1), 0.5f),
                                listOf(stroke1Named, stroke2Locked, region1Faded, region2Hidden, region3Reviewed),
                                Triple(6, 3, 4),
                            ),
                            step(
                                HistoryLabel.Move(stroke(2)),
                                listOf(stroke1Named, stroke2Moved, region1Faded, region2Hidden, region3Reviewed),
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
                        ),
                    current = 15,
                ),
            hasUnexportedChanges = true,
        )

    /** The Draft that fixtures/draft-v2-encoded.json holds: [v1] with the template offer closed. */
    val v2: Draft = v1.copy(templateOfferClosed = true)

    /**
     * The Draft that fixtures/draft-v3-encoded.json holds: [v2] with per-image export choices and one more step, Show on
     * Export's hidden layer warning, which shows region 2 again. Versions 4 to 6 hold the same Draft, since they only
     * added or dropped keys that nothing reads any more.
     */
    val v3: Draft =
        v2.copy(
            history =
                v2.history.copy(
                    steps =
                        v2.history.steps +
                            step(
                                HistoryLabel.ShowHiddenLayers(1),
                                listOf(region2, stroke2Moved, region1Faded, region3Resized),
                                Triple(7, 3, 5),
                                cropped,
                            ),
                    current = 16,
                ),
            export = ExportChoices(ExportFormat.Webp, 75),
        )

    private val selectedBox = RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(400f, 300f), 160f, 90f, 10f))
    private val selectedHole = RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(420f, 300f), 40f, 40f, 10f, square = true))
    private val movedBox = RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(430f, 320f), 160f, 90f, 10f))
    private val movedHole = RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(450f, 320f), 40f, 40f, 10f, square = true))
    private val grownBox = RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(440f, 320f), 180f, 90f, 10f))
    private val lasso =
        RegionPart(CombineOp.Add, RegionPrimitive.Lasso(listOf(Point(700f, 100f), Point(780f, 140f), Point(720f, 220f))))

    /**
     * The Draft that fixtures/draft-v8-encoded.json holds: [v3] with a live selection drawn, cut into, moved, resized
     * and dropped, then a new one drawn, which is the current step.
     */
    val v8: Draft =
        v3.copy(
            history =
                v3.history.copy(
                    steps =
                        v3.history.steps +
                            listOf(
                                HistoryLabel.Select(SelectionShape.Rectangle) to listOf(selectedBox),
                                HistoryLabel.Select(SelectionShape.Ellipse, square = true, op = CombineOp.Subtract) to
                                    listOf(selectedBox, selectedHole),
                                HistoryLabel.MoveSelection to listOf(movedBox, movedHole),
                                HistoryLabel.ResizeSelection to listOf(grownBox, movedHole),
                                HistoryLabel.Deselect to emptyList(),
                                HistoryLabel.Select(SelectionShape.Lasso) to listOf(lasso),
                            ).map { (label, selection) ->
                                step(
                                    label,
                                    listOf(region2, stroke2Moved, region1Faded, region3Resized),
                                    Triple(7, 3, 5),
                                    cropped,
                                    selection,
                                )
                            },
                    current = 24,
                ),
        )
}
