package moe.nikableh.censorka.domain.history

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.LayerTransform
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.polygonRegion
import moe.nikableh.censorka.domain.geometry.transformed
import moe.nikableh.censorka.domain.geometry.translated
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TransformRunTest {
    private val drawn = polygonRegion(listOf(Point(10f, 10f), Point(90f, 10f), Point(50f, 80f)), RedactionStyle.Solid())
    private val opened = Document(ImageSize(400, 300)).addLayer(drawn).first
    private val layer = opened.layers.single()
    private val start = History.start(opened)

    private fun History.with(
        label: HistoryLabel,
        change: (LayerShape) -> LayerShape,
    ) = record(label, document.updateLayer(layer.id) { it.copy(shape = change(it.shape)) })

    private fun History.moved() = with(HistoryLabel.Move(listOf(layer.ref))) { it.translated(Point(5f, 0f)) }

    private fun History.turned(degrees: Float) =
        with(HistoryLabel.Rotate(layer.ref, degrees)) { it.transformed(LayerTransform(degrees = degrees)) }

    private fun History.reshaped() =
        with(HistoryLabel.Reshape(layer.ref)) {
            polygonRegion(listOf(Point(0f, 0f), Point(90f, 10f), Point(50f, 80f)), RedactionStyle.Solid())
        }

    @Test
    fun aRunGoesBackToTheStepItIsGivenAndAddsUpItsTurns() {
        val history =
            start
                .moved()
                .turned(10f)
                .moved()
                .turned(-25f)
        assertEquals(TransformRun(drawn, -15f), history.transformRun(layer.id, from = 0))
        assertEquals(
            TransformRun(
                history.steps[2]
                    .document.layers
                    .single()
                    .shape,
                -25f,
            ),
            history.transformRun(layer.id, from = 2),
        )
        assertEquals(
            TransformRun(
                history.document.layers
                    .single()
                    .shape,
                0f,
            ),
            history.transformRun(layer.id, from = 4),
        )
    }

    @Test
    fun anUndoneStepIsNoPartOfIt() {
        val history = start.turned(10f).turned(30f)
        assertEquals(TransformRun(drawn, 10f), history.undo().transformRun(layer.id, from = 0))
        // Undone past the step it is given, so nothing has happened since
        assertEquals(TransformRun(drawn, 0f), history.jumpTo(0).transformRun(layer.id, from = 1))
    }

    @Test
    fun aCornerEditEndsTheRunBeforeIt() {
        val reshaped = start.turned(10f).reshaped()
        assertEquals(
            TransformRun(
                reshaped.document.layers
                    .single()
                    .shape,
                5f,
            ),
            reshaped.turned(5f).transformRun(layer.id, from = 0),
        )
    }

    @Test
    fun aChangeThatLeavesTheShapeAloneDoesNotEndIt() {
        val moved = start.moved()
        val hidden =
            moved.record(
                HistoryLabel.SetHidden(listOf(layer.ref), true),
                moved.document.updateLayer(layer.id) { it.copy(hidden = true) },
            )
        assertEquals(TransformRun(drawn, 0f), hidden.transformRun(layer.id, from = 0))
    }

    @Test
    fun aNewStyleDoesNotEndItAndTheStartTakesIt() {
        val restyled =
            start.turned(10f).with(HistoryLabel.ChangeStyle(layer.ref)) { (it as LayerShape.Region).copy(style = RedactionStyle.SmartFill) }
        val drawnInIt = drawn.copy(style = RedactionStyle.SmartFill)
        assertEquals(TransformRun(drawnInIt, 10f), restyled.transformRun(layer.id, from = 0))
        assertEquals(TransformRun(drawnInIt, 15f), restyled.turned(5f).transformRun(layer.id, from = 0))
    }

    @Test
    fun aLayerThatIsNotThereHasNone() = assertNull(start.transformRun(LayerId(9), from = 0))
}
