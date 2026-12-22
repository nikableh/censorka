package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.util.lerp
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Perspective
import moe.nikableh.censorka.domain.geometry.Point

/** Where crop's canvas has the picture, all on screen. The glide in and out of the Corners step runs between two of these. */
internal class CropPose(
    /** Takes a photo pixel to the screen. */
    val photo: (Point) -> Offset,
    /** The hole in the mask, clockwise from its top left before any flip. */
    val hole: List<Offset>,
    /** The edge of the image, in the same order. */
    val picture: List<Offset>,
    /** How much the surround hides of the photo past [picture]: 1 on a flat page, which has nothing there, and 0 on the photo. */
    val cover: Float,
) {
    /**
     * This pose [fraction] of the way to [end]. The page of [by] goes straight from its place in one to its place in the
     * other, and takes the photo with it.
     */
    fun towards(
        end: CropPose,
        by: PageCorners,
        fraction: Float,
    ): CropPose {
        fun mix(
            from: List<Offset>,
            to: List<Offset>,
        ) = from.zip(to) { a, b -> lerp(a, b, fraction) }
        val page = Perspective.between(by.points, mix(by.points.map(photo), by.points.map(end.photo)).map(Offset::toPoint))
        return CropPose(
            photo = { page.map(it).toOffset() },
            hole = mix(hole, end.hole),
            picture = mix(picture, end.picture),
            cover = lerp(cover, end.cover, fraction),
        )
    }

    /** Draws the photo in place, or null while a flip has squeezed it flat. The page of [by] lies in front of the camera. */
    fun photoMatrix(by: PageCorners): Matrix? =
        Perspective
            .between(by.points, by.points.map(photo).map(Offset::toPoint))
            .toMatrix()
            .takeIf { matrix -> matrix.values.all(Float::isFinite) }
}

private fun Perspective.toMatrix(): Matrix {
    val rows = rows().map(Double::toFloat)
    return Matrix().apply {
        values[Matrix.ScaleX] = rows[0]
        values[Matrix.SkewX] = rows[1]
        values[Matrix.TranslateX] = rows[2]
        values[Matrix.SkewY] = rows[3]
        values[Matrix.ScaleY] = rows[4]
        values[Matrix.TranslateY] = rows[5]
        values[Matrix.Perspective0] = rows[6]
        values[Matrix.Perspective1] = rows[7]
        values[Matrix.Perspective2] = rows[8]
    }
}

/** The outline through [points], or with [outside] all of that rectangle but what they enclose. */
internal fun outlinePath(
    points: List<Offset>,
    outside: Rect? = null,
): Path =
    Path().apply {
        fillType = PathFillType.EvenOdd
        outside?.let(::addRect)
        points.forEachIndexed { i, point -> if (i == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
        close()
    }

internal fun Offset.toPoint() = Point(x, y)

internal fun Point.toOffset() = Offset(x, y)
