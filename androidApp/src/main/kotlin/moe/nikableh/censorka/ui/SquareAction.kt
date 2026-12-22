package moe.nikableh.censorka.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes

/**
 * `components.squareAction`, an icon beside a 56 dp button. A long press shows its [label]. With a [refusal] it draws
 * greyed but still takes the tap, so the screen can say why.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SquareAction(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    working: Boolean = false,
    refusal: String? = null,
) {
    val colors = ButtonDefaults.filledTonalButtonColors()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above, Spacing.s6),
        tooltip = { TextTooltip(label) },
        state = rememberTooltipState(),
    ) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier =
                modifier
                    .size(Sizes.row)
                    .semantics { contentDescription = label }
                    .refusedBy(refusal),
            shape = MaterialTheme.shapes.largeIncreased,
            color = if (enabled) colors.containerColor else colors.disabledContainerColor,
            contentColor = if (enabled && refusal == null) colors.contentColor else CensorkaTheme.colors.onSurfaceDisabled,
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (working) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(IconSizes.large),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        strokeWidth = Strokes.regular,
                    )
                } else {
                    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.large))
                }
            }
        }
    }
}
