package moe.nikableh.censorka.domain.geometry

import kotlin.math.abs
import kotlin.test.assertTrue

fun assertClose(
    expected: Float,
    actual: Float,
    tolerance: Float = 1e-3f,
    message: String = "",
) {
    assertTrue(abs(expected - actual) <= tolerance, "Expected $expected but was $actual. $message")
}

fun assertClose(
    expected: Point,
    actual: Point,
    tolerance: Float = 1e-3f,
    message: String = "",
) {
    assertTrue(expected.distanceTo(actual) <= tolerance, "Expected $expected but was $actual. $message")
}

fun assertClose(
    expected: Rect,
    actual: Rect,
    tolerance: Float = 1e-3f,
) {
    assertClose(expected.left, actual.left, tolerance, "left of $actual")
    assertClose(expected.top, actual.top, tolerance, "top of $actual")
    assertClose(expected.right, actual.right, tolerance, "right of $actual")
    assertClose(expected.bottom, actual.bottom, tolerance, "bottom of $actual")
}
