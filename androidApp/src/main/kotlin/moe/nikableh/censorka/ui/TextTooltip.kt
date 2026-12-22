package moe.nikableh.censorka.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** `components.tooltip`, for the tooltip slot of a `TooltipBox`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TooltipScope.TextTooltip(
    text: String,
    modifier: Modifier = Modifier,
) {
    PlainTooltip(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        containerColor = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
    ) { Text(text = text, style = MaterialTheme.typography.bodySmall) }
}
