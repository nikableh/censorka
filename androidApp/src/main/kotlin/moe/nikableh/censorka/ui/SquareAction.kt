package moe.nikableh.censorka.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Strokes

/**
 * `components.squareAction`, an icon beside a 56 dp button. With a [refusal] it draws greyed but still takes the tap,
 * so the screen can say why.
 */
@Composable
fun SquareAction(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    working: Boolean = false,
    refusal: String? = null,
) {
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .size(Sizes.row)
                .semantics { contentDescription = label }
                .refusedBy(refusal),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (refusal == null) MaterialTheme.colorScheme.onSecondaryContainer else CensorkaTheme.colors.onSurfaceDisabled,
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
