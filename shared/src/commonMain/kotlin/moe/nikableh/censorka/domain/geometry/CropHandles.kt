package moe.nikableh.censorka.domain.geometry

import kotlin.math.min

/** The part of [frame] a touch at [point] grabs, both on screen, or null when it misses the frame by more than [reach]. */
fun cropGrab(
    frame: Rect,
    point: Point,
    reach: Float,
): CropGrab? {
    // Inside the frame a handle keeps to its third of the side, so on a small frame the corners leave the sides free
    val insideX = min(reach, frame.width / THIRDS)
    val insideY = min(reach, frame.height / THIRDS)
    val left = point.x in (frame.left - reach)..(frame.left + insideX)
    val right = point.x in (frame.right - insideX)..(frame.right + reach)
    val top = point.y in (frame.top - reach)..(frame.top + insideY)
    val bottom = point.y in (frame.bottom - insideY)..(frame.bottom + reach)
    val inX = point.x in (frame.left - reach)..(frame.right + reach)
    val inY = point.y in (frame.top - reach)..(frame.bottom + reach)
    return when {
        left && top -> CropGrab.TopLeft
        right && top -> CropGrab.TopRight
        left && bottom -> CropGrab.BottomLeft
        right && bottom -> CropGrab.BottomRight
        left && inY -> CropGrab.Left
        right && inY -> CropGrab.Right
        top && inX -> CropGrab.Top
        bottom && inX -> CropGrab.Bottom
        point in frame -> CropGrab.Move
        else -> null
    }
}

/** A handle keeps to this part of a small frame's side. */
private const val THIRDS = 3
