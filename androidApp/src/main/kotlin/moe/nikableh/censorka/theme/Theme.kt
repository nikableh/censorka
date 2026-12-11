package moe.nikableh.censorka.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle

/** Roles M3 has no slot for. */
@Immutable
data class CensorkaColors(
    val canvas: Color,
    val floatingSurface: Color,
    val onSurfaceMuted: Color,
    val onSurfaceDisabled: Color,
    val scrim: Color,
    val overlay: OverlayColors = OverlayColors,
    /** Dark theme drops the level 1 shadow and the edge hairline, as `elevation` says. */
    val isDark: Boolean = false,
)

/** Shapes and text styles M3 has no slot for. */
@Immutable
data class CensorkaExtras(
    val glyph: Shape = RoundedCornerShape(Radii.glyph),
    val chip: Shape = RoundedCornerShape(Radii.chip),
    val panel: Shape = RoundedCornerShape(Radii.panel),
    val bodyCompact: TextStyle = TypeTokens.bodyCompact,
    val monoSmall: TextStyle = TypeTokens.monoSmall,
    val monoMedium: TextStyle = TypeTokens.monoMedium,
    val monoLarge: TextStyle = TypeTokens.monoLarge,
    val monoDisplay: TextStyle = TypeTokens.monoDisplay,
)

private val LocalCensorkaColors = staticCompositionLocalOf { LightRoles.censorkaColors() }
private val LocalCensorkaExtras = staticCompositionLocalOf { CensorkaExtras() }

object CensorkaTheme {
    val colors: CensorkaColors
        @Composable @ReadOnlyComposable
        get() = LocalCensorkaColors.current

    val extras: CensorkaExtras
        @Composable @ReadOnlyComposable
        get() = LocalCensorkaExtras.current
}

private fun ColorRoles.censorkaColors(dark: Boolean = false) =
    CensorkaColors(
        canvas = canvas,
        floatingSurface = floatingSurface,
        onSurfaceMuted = onSurfaceMuted,
        onSurfaceDisabled = onSurfaceDisabled,
        scrim = scrim,
        isDark = dark,
    )

// The tokens fill 26 slots. The rest take the nearest listed role so no M3 baseline colour shows.
internal fun ColorRoles.colorScheme(dark: Boolean): ColorScheme {
    val scheme = if (dark) darkColorScheme() else lightColorScheme()
    return scheme.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = secondaryContainer,
        onPrimaryContainer = onSecondaryContainer,
        inversePrimary = inversePrimary,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiaryFixed,
        onTertiary = onTertiaryFixed,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onSurface,
        surface = background,
        onSurface = onSurface,
        surfaceVariant = surfaceContainerHighest,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = primary,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        error = error,
        onError = background,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        outline = outline,
        outlineVariant = outlineVariant,
        scrim = Color.Black,
        surfaceBright = background,
        surfaceDim = canvas,
        surfaceContainerLowest = background,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        primaryFixed = secondaryContainer,
        primaryFixedDim = secondaryContainer,
        onPrimaryFixed = onSecondaryContainer,
        onPrimaryFixedVariant = onSecondaryContainer,
        secondaryFixed = secondaryContainer,
        secondaryFixedDim = secondaryContainer,
        onSecondaryFixed = onSecondaryContainer,
        onSecondaryFixedVariant = onSecondaryContainer,
        tertiaryFixed = tertiaryFixed,
        tertiaryFixedDim = tertiaryFixed,
        onTertiaryFixed = onTertiaryFixed,
        onTertiaryFixedVariant = onTertiaryFixed,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CensorkaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val roles = if (darkTheme) DarkRoles else LightRoles
    CompositionLocalProvider(
        LocalCensorkaColors provides roles.censorkaColors(darkTheme),
        LocalCensorkaExtras provides CensorkaExtras(),
    ) {
        MaterialExpressiveTheme(
            colorScheme = roles.colorScheme(darkTheme),
            typography = CensorkaTypography,
            shapes = CensorkaShapes,
            content = content,
        )
    }
}
