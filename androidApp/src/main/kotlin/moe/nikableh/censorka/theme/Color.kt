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
        background = Color(0xFFFAFAEE),
        canvas = Color(0xFFDDDED1),
        surfaceContainerLow = Color(0xFFF4F5E8),
        surfaceContainer = Color(0xFFEEEFE3),
        surfaceContainerHigh = Color(0xFFE8E9DD),
        surfaceContainerHighest = Color(0xFFDDDED2),
        floatingSurface = Color(red = 250, green = 250, blue = 238, alpha = 245),
        onSurface = Color(0xFF1A1C16),
        onSurfaceVariant = Color(0xFF44483D),
        onSurfaceMuted = Color(0xFF5F6257),
        onSurfaceDisabled = Color(0xFFA9AC9F),
        outline = Color(0xFF75786C),
        outlineVariant = Color(0xFFC5C8B9),
        primary = Color(0xFF3F6200),
        onPrimary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD5E5B5),
        onSecondaryContainer = Color(0xFF141E00),
        tertiaryFixed = Color(0xFFBBECE6),
        onTertiaryFixed = Color(0xFF00201E),
        tertiaryContainer = Color(0xFFCDEEEA),
        onTertiaryContainer = Color(0xFF00201E),
        error = Color(0xFFBA1A1A),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        inverseSurface = Color(0xFF2F312A),
        inverseOnSurface = Color(0xFFF1F2E6),
        inversePrimary = Color(0xFFA3D554),
        scrim = Color(red = 0, green = 0, blue = 0, alpha = 82),
    )

val DarkRoles =
    ColorRoles(
        background = Color(0xFF12140E),
        canvas = Color(0xFF0B0D08),
        surfaceContainerLow = Color(0xFF1A1C16),
        surfaceContainer = Color(0xFF1E211A),
        surfaceContainerHigh = Color(0xFF292B24),
        surfaceContainerHighest = Color(0xFF33362E),
        floatingSurface = Color(red = 30, green = 33, blue = 26, alpha = 240),
        onSurface = Color(0xFFE3E3D8),
        onSurfaceVariant = Color(0xFFC5C8B9),
        onSurfaceMuted = Color(0xFF9DA093),
        onSurfaceDisabled = Color(0xFF6F7267),
        outline = Color(0xFF8F9285),
        outlineVariant = Color(0xFF45483D),
        primary = Color(0xFFBDEA5F),
        onPrimary = Color(0xFF1F3700),
        secondaryContainer = Color(0xFF3F4A2D),
        onSecondaryContainer = Color(0xFFDBE7C2),
        tertiaryFixed = Color(0xFF9FD0CB),
        onTertiaryFixed = Color(0xFF00201E),
        tertiaryContainer = Color(0xFF1E4E4A),
        onTertiaryContainer = Color(0xFFBBECE6),
        error = Color(0xFFFFB4AB),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        inverseSurface = Color(0xFFE3E3D8),
        inverseOnSurface = Color(0xFF2F312A),
        inversePrimary = Color(0xFF3F6200),
        scrim = Color(red = 0, green = 0, blue = 0, alpha = 128),
    )

/** Colours on the photo, the same in both themes, from `overlay`. */
@Immutable
object OverlayColors {
    val accent = Color(0xFFBDEA5F)
    val onAccent = Color(0xFF1F3700)
    val ink = Color(0xFF12140E)
    val inkFaint = Color(red = 18, green = 20, blue = 14, alpha = 41)
    val inkSoft = Color(red = 18, green = 20, blue = 14, alpha = 77)
    val mask = Color(red = 18, green = 20, blue = 14, alpha = 158)
    val pill = Color(red = 18, green = 20, blue = 14, alpha = 219)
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
