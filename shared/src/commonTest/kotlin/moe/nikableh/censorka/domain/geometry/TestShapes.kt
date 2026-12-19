package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive

fun testLayer(
    id: Long,
    shape: LayerShape,
    hidden: Boolean = false,
    locked: Boolean = false,
): Layer = Layer(LayerId(id), id.toInt(), shape, RedactionStyle.Solid(), hidden = hidden, locked = locked)

fun stroke(
    vararg points: Point,
    width: Float = 10f,
): LayerShape.Stroke = LayerShape.Stroke.single(points.toList(), width, EndCaps.Round)

/** A stroke the ruler drew. */
fun bar(
    start: Point,
    end: Point,
    width: Float = 10f,
): LayerShape.Stroke = LayerShape.Stroke.single(listOf(start, end), width, EndCaps.Round, ruler = true)

fun region(vararg parts: Pair<CombineOp, RegionPrimitive>): LayerShape.Region =
    LayerShape.Region(parts.map { (op, primitive) -> RegionPart(op, primitive) })

fun add(primitive: RegionPrimitive): Pair<CombineOp, RegionPrimitive> = CombineOp.Add to primitive

fun subtract(primitive: RegionPrimitive): Pair<CombineOp, RegionPrimitive> = CombineOp.Subtract to primitive

/** [grow] without the reach, for tests that check the reach elsewhere. */
fun LayerShape.grown(amount: Float): LayerShape = grow(amount).value

/** [grow] without the reach, for tests that check the reach elsewhere. */
fun RegionPrimitive.grown(amount: Float): List<RegionPrimitive> = grow(amount).value

/** An axis-aligned rectangle given by its edges. */
fun rectangle(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
): RegionPrimitive.Rectangle = RegionPrimitive.Rectangle(Point((left + right) / 2, (top + bottom) / 2), right - left, bottom - top)
