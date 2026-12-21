package moe.nikableh.censorka.domain.geometry

/** Which part of the crop frame a finger holds. */
enum class CropGrab(
    val left: Boolean = false,
    val top: Boolean = false,
    val right: Boolean = false,
    val bottom: Boolean = false,
) {
    TopLeft(left = true, top = true),
    TopRight(right = true, top = true),
    BottomLeft(left = true, bottom = true),
    BottomRight(right = true, bottom = true),
    Left(left = true),
    Top(top = true),
    Right(right = true),
    Bottom(bottom = true),
    Move,
}
