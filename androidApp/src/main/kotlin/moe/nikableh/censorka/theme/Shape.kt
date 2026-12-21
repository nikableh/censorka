package moe.nikableh.censorka.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Corner radii from docs/theme-tokens.json `shape`. `full` is CircleShape and has no number. */
object Radii {
    val none = 0.dp
    val glyph = 2.dp
    val extraSmall = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val chip = 14.dp
    val large = 16.dp
    val largeIncreased = 20.dp
    val panel = 24.dp
    val extraLarge = 28.dp
    val extraLargeIncreased = 32.dp

    val byName: Map<String, Dp>
        get() =
            mapOf(
                "none" to none,
                "glyph" to glyph,
                "extraSmall" to extraSmall,
                "small" to small,
                "medium" to medium,
                "chip" to chip,
                "large" to large,
                "largeIncreased" to largeIncreased,
                "panel" to panel,
                "extraLarge" to extraLarge,
                "extraLargeIncreased" to extraLargeIncreased,
            )
}

internal val CensorkaShapes =
    Shapes(
        extraSmall = RoundedCornerShape(Radii.extraSmall),
        small = RoundedCornerShape(Radii.small),
        medium = RoundedCornerShape(Radii.medium),
        large = RoundedCornerShape(Radii.large),
        largeIncreased = RoundedCornerShape(Radii.largeIncreased),
        extraLarge = RoundedCornerShape(Radii.extraLarge),
        extraLargeIncreased = RoundedCornerShape(Radii.extraLargeIncreased),
    )

/** Compose shadow elevations from `elevation`. */
object Elevations {
    val none = 0.dp
    val level1 = 1.dp
    val level2 = 3.dp
    val level3 = 6.dp
    val level4 = 8.dp
}

/** `elevation.sheet`. Compose elevation only casts down, so the sheet draws this shadow itself. */
object SheetShadow {
    val offsetY = (-8).dp
    val blur = 24.dp
    val color = Color(red = 0, green = 0, blue = 0, alpha = 115)
}

/** `elevation.dockedPanel`, cast up from the editor's panel. */
object PanelShadow {
    val offsetY = (-3).dp
    val blur = 12.dp
    val color = Color(red = 0, green = 0, blue = 0, alpha = 33)
}
