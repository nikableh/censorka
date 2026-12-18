package moe.nikableh.censorka.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Theme colour roles from docs/theme-tokens.json `color`. */
@Immutable
data class ColorRoles(
    val background: Color,
    val canvas: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val floatingSurface: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val onSurfaceMuted: Color,
    val onSurfaceDisabled: Color,
    val outline: Color,
    val outlineVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiaryFixed: Color,
    val onTertiaryFixed: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val inverseSurface: Color,
    val inverseOnSurface: Color,
    val inversePrimary: Color,
    val scrim: Color,
) {
    val byName: Map<String, Color>
        get() =
            mapOf(
                "background" to background,
                "canvas" to canvas,
                "surfaceContainerLow" to surfaceContainerLow,
                "surfaceContainer" to surfaceContainer,
                "surfaceContainerHigh" to surfaceContainerHigh,
                "surfaceContainerHighest" to surfaceContainerHighest,
                "floatingSurface" to floatingSurface,
                "onSurface" to onSurface,
                "onSurfaceVariant" to onSurfaceVariant,
                "onSurfaceMuted" to onSurfaceMuted,
                "onSurfaceDisabled" to onSurfaceDisabled,
                "outline" to outline,
                "outlineVariant" to outlineVariant,
                "primary" to primary,
                "onPrimary" to onPrimary,
                "secondaryContainer" to secondaryContainer,
                "onSecondaryContainer" to onSecondaryContainer,
                "tertiaryFixed" to tertiaryFixed,
                "onTertiaryFixed" to onTertiaryFixed,
                "tertiaryContainer" to tertiaryContainer,
                "onTertiaryContainer" to onTertiaryContainer,
                "error" to error,
                "errorContainer" to errorContainer,
                "onErrorContainer" to onErrorContainer,
                "inverseSurface" to inverseSurface,
                "inverseOnSurface" to inverseOnSurface,
                "inversePrimary" to inversePrimary,
                "scrim" to scrim,
            )
}

val LightRoles =
    ColorRoles(
        background = Color(0xFFFCF8FF),
        canvas = Color(0xFFDFDCE5),
        surfaceContainerLow = Color(0xFFF6F2FB),
        surfaceContainer = Color(0xFFF0EDF5),
        surfaceContainerHigh = Color(0xFFEAE7EF),
        surfaceContainerHighest = Color(0xFFDFDCE4),
        floatingSurface = Color(red = 252, green = 248, blue = 255, alpha = 245),
        onSurface = Color(0xFF1B1B20),
        onSurfaceVariant = Color(0xFF47454F),
        onSurfaceMuted = Color(0xFF616068),
        onSurfaceDisabled = Color(0xFFACA9B3),
        outline = Color(0xFF77767F),
        outlineVariant = Color(0xFFC8C5D0),
        primary = Color(0xFF4E4BB2),
        onPrimary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDEDBFF),
        onSecondaryContainer = Color(0xFF181737),
        tertiaryFixed = Color(0xFFFFD8EA),
        onTertiaryFixed = Color(0xFF2A1421),
        tertiaryContainer = Color(0xFFFFDFED),
        onTertiaryContainer = Color(0xFF2A1421),
        error = Color(0xFFBA1A1A),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        inverseSurface = Color(0xFF302F35),
        inverseOnSurface = Color(0xFFF3EFF8),
        inversePrimary = Color(0xFFC3C0FF),
        scrim = Color(red = 0, green = 0, blue = 0, alpha = 82),
    )

val DarkRoles =
    ColorRoles(
        background = Color(0xFF131318),
        canvas = Color(0xFF0C0C10),
        surfaceContainerLow = Color(0xFF1B1B20),
        surfaceContainer = Color(0xFF201F25),
        surfaceContainerHigh = Color(0xFF2A292F),
        surfaceContainerHighest = Color(0xFF35343B),
        floatingSurface = Color(red = 32, green = 31, blue = 37, alpha = 240),
        onSurface = Color(0xFFE5E1E8),
        onSurfaceVariant = Color(0xFFC8C5D0),
        onSurfaceMuted = Color(0xFFA09DA7),
        onSurfaceDisabled = Color(0xFF717078),
        outline = Color(0xFF928F99),
        outlineVariant = Color(0xFF47464E),
        primary = Color(0xFFC3C0FF),
        onPrimary = Color(0xFF241C88),
        secondaryContainer = Color(0xFF45445D),
        onSecondaryContainer = Color(0xFFE2DFFD),
        tertiaryFixed = Color(0xFFEBB9D2),
        onTertiaryFixed = Color(0xFF2A1421),
        tertiaryContainer = Color(0xFF603B50),
        onTertiaryContainer = Color(0xFFFFD8EA),
        error = Color(0xFFFFB4AB),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        inverseSurface = Color(0xFFE5E1E8),
        inverseOnSurface = Color(0xFF302F35),
        inversePrimary = Color(0xFF4E4BB2),
        scrim = Color(red = 0, green = 0, blue = 0, alpha = 128),
    )

/** Colours on the photo, the same in both themes, from `overlay`. */
@Immutable
object OverlayColors {
    val accent = Color(0xFFC3C0FF)
    val onAccent = Color(0xFF241C88)
    val ink = Color(0xFF131318)
    val inkFaint = Color(red = 19, green = 19, blue = 24, alpha = 41)
    val inkSoft = Color(red = 19, green = 19, blue = 24, alpha = 77)
    val mask = Color(red = 19, green = 19, blue = 24, alpha = 158)
    val pill = Color(red = 19, green = 19, blue = 24, alpha = 219)
    val paper = Color(0xFFFFFFFF)
    val paperStrong = Color(red = 255, green = 255, blue = 255, alpha = 230)
    val paperSoft = Color(red = 255, green = 255, blue = 255, alpha = 115)
    val paperFaint = Color(red = 255, green = 255, blue = 255, alpha = 41)
    val backdrop = Color(0xFF000000)
    val shade = Color(red = 0, green = 0, blue = 0, alpha = 153)

    val byName: Map<String, Color>
        get() =
            mapOf(
                "accent" to accent,
                "onAccent" to onAccent,
                "ink" to ink,
                "inkFaint" to inkFaint,
                "inkSoft" to inkSoft,
                "mask" to mask,
                "pill" to pill,
                "paper" to paper,
                "paperStrong" to paperStrong,
                "paperSoft" to paperSoft,
                "paperFaint" to paperFaint,
                "backdrop" to backdrop,
                "shade" to shade,
            )
}

/** Drawn art that is not a theme token, listed under `excluded` in docs/theme-tokens.json. */
object ArtColors {
    val page = Color(0xFFFFFFFF)
    val heading = Color(0xFF2E2D2A)
    val line = Color(0xFFB9B6AA)
    val bar = Color(0xFF000000)
    val pageShadowLight = Color(red = 0, green = 0, blue = 0, alpha = 46)
    val pageShadowDark = Color(red = 0, green = 0, blue = 0, alpha = 102)

    /** The paper and text lines in the style card tiles of frame 3. */
    val tilePaper = Color(0xFFEDEBE3)
    val tileText = Color(0xFF3B3A36)
    val tileSmartFill = Color(0xFFE4E1D7)
    val tileSmartFillEdge = Color(0xFF8A877C)

    /** The pixelate tile's twelve blocks, two rows of six, left to right. */
    val tileBlocks =
        listOf(
            Color(0xFF5A5953),
            Color(0xFFBEBBB0),
            Color(0xFF8D8A80),
            Color(0xFFD9D6CC),
            Color(0xFF77746B),
            Color(0xFFA9A69C),
            Color(0xFFC9C6BB),
            Color(0xFF6B6962),
            Color(0xFFDAD7CD),
            Color(0xFF84817A),
            Color(0xFFB4B1A6),
            Color(0xFF5F5D57),
        )

    /** The hue slider of frame 33. */
    val hues =
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000),
        )
}
