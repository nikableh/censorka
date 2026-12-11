package moe.nikableh.censorka.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import moe.nikableh.censorka.R

// Font(res, weight) alone does not set the variable weight axis, so each weight passes it explicitly.
private fun flex(weight: Int) =
    Font(
        R.font.roboto_flex,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    )

val RobotoFlex = FontFamily(flex(400), flex(500), flex(600), flex(650), flex(700))

val RobotoMono =
    FontFamily(
        Font(
            R.font.roboto_mono,
            weight = FontWeight(500),
            variationSettings = FontVariation.Settings(FontVariation.weight(500)),
        ),
    )

// Half the leading above and half below on every line, as the frames lay out text. Compose would otherwise
// trim it from the first and last line, and every block of text would come out shorter than its frame.
private val FrameLineHeight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private fun style(
    size: Int,
    lineHeight: Int,
    weight: Int,
    tracking: Double = 0.0,
    family: FontFamily = RobotoFlex,
) = TextStyle(
    fontFamily = family,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    fontWeight = FontWeight(weight),
    letterSpacing = tracking.sp,
    lineHeightStyle = FrameLineHeight,
)

/** Every style in docs/theme-tokens.json `typography.styles`, by token name. */
object TypeTokens {
    val headlineMedium = style(28, 36, 600)
    val headlineMediumEmphasized = style(28, 36, 700)
    val headlineSmallEmphasized = style(24, 32, 650)
    val titleLarge = style(22, 28, 600)
    val titleLargeEmphasized = style(22, 28, 650)
    val titleMedium = style(16, 24, 650)
    val titleSmall = style(15, 20, 600)
    val bodyLarge = style(16, 24, 400)
    val bodyMedium = style(14, 20, 400)
    val bodyCompact = style(13, 18, 400)
    val bodySmall = style(12, 16, 400)
    val labelLarge = style(14, 20, 600, tracking = 0.1)
    val labelLargeEmphasized = style(14, 20, 650, tracking = 0.1)
    val labelSmall = style(12, 16, 650)
    val monoSmall = style(13, 20, 500, family = RobotoMono)
    val monoMedium = style(14, 20, 500, family = RobotoMono)
    val monoLarge = style(16, 24, 500, family = RobotoMono)
    val monoDisplay = style(18, 24, 500, family = RobotoMono)

    val byName: Map<String, TextStyle>
        get() =
            mapOf(
                "headlineMedium" to headlineMedium,
                "headlineMediumEmphasized" to headlineMediumEmphasized,
                "headlineSmallEmphasized" to headlineSmallEmphasized,
                "titleLarge" to titleLarge,
                "titleLargeEmphasized" to titleLargeEmphasized,
                "titleMedium" to titleMedium,
                "titleSmall" to titleSmall,
                "bodyLarge" to bodyLarge,
                "bodyMedium" to bodyMedium,
                "bodyCompact" to bodyCompact,
                "bodySmall" to bodySmall,
                "labelLarge" to labelLarge,
                "labelLargeEmphasized" to labelLargeEmphasized,
                "labelSmall" to labelSmall,
                "monoSmall" to monoSmall,
                "monoMedium" to monoMedium,
                "monoLarge" to monoLarge,
                "monoDisplay" to monoDisplay,
            )
}

// Slots the tokens leave out keep M3 sizes but take Roboto Flex, so no system font slips in.
// Lazy, because TypeTokens calls back into this file while it loads and would read its own styles as null.
internal val CensorkaTypography: Typography by lazy {
    val base = Typography()
    Typography(
        displayLarge = base.displayLarge.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        displayMedium = base.displayMedium.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        displaySmall = base.displaySmall.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        headlineLarge = base.headlineLarge.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        headlineMedium = TypeTokens.headlineMedium,
        headlineSmall = TypeTokens.headlineSmallEmphasized,
        titleLarge = TypeTokens.titleLarge,
        titleMedium = TypeTokens.titleMedium,
        titleSmall = TypeTokens.titleSmall,
        bodyLarge = TypeTokens.bodyLarge,
        bodyMedium = TypeTokens.bodyMedium,
        bodySmall = TypeTokens.bodySmall,
        labelLarge = TypeTokens.labelLarge,
        labelMedium = base.labelMedium.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        labelSmall = TypeTokens.labelSmall,
        displayLargeEmphasized = base.displayLargeEmphasized.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        displayMediumEmphasized = base.displayMediumEmphasized.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        displaySmallEmphasized = base.displaySmallEmphasized.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        headlineLargeEmphasized = base.headlineLargeEmphasized.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        headlineMediumEmphasized = TypeTokens.headlineMediumEmphasized,
        headlineSmallEmphasized = TypeTokens.headlineSmallEmphasized,
        titleLargeEmphasized = TypeTokens.titleLargeEmphasized,
        titleMediumEmphasized = TypeTokens.titleMedium,
        titleSmallEmphasized = TypeTokens.titleSmall,
        bodyLargeEmphasized = base.bodyLargeEmphasized.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        bodyMediumEmphasized = base.bodyMediumEmphasized.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        bodySmallEmphasized = base.bodySmallEmphasized.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        labelLargeEmphasized = TypeTokens.labelLargeEmphasized,
        labelMediumEmphasized = base.labelMediumEmphasized.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
        labelSmallEmphasized = base.labelSmallEmphasized.copy(fontFamily = RobotoFlex, lineHeightStyle = FrameLineHeight),
    )
}
