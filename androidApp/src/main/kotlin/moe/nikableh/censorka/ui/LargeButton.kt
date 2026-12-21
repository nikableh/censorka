package moe.nikableh.censorka.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing

private val LargePadding = PaddingValues(start = Spacing.s20, end = Spacing.s24)

/**
 * `components.buttonLarge`, 56 dp, filled or tonal. With a [refusal] it draws greyed but still takes the tap, so the
 * screen can say why.
 */
@Composable
fun LargeButton(
    text: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tonal: Boolean = false,
    enabled: Boolean = true,
    refusal: String? = null,
) {
    val sized = modifier.fillMaxWidth().heightIn(min = Sizes.row).refusedBy(refusal)
    val content: @Composable RowScope.() -> Unit = {
        Icon(painter = painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.large))
        Spacer(Modifier.width(Spacing.s8))
        Text(text = text, style = MaterialTheme.typography.titleMedium)
    }
    if (tonal) {
        FilledTonalButton(
            onClick = onClick,
            modifier = sized,
            enabled = enabled,
            shape = CircleShape,
            colors = ButtonDefaults.filledTonalButtonColors().refusedIf(refusal != null),
            contentPadding = LargePadding,
            content = content,
        )
    } else {
        Button(
            onClick = onClick,
            modifier = sized,
            enabled = enabled,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors().refusedIf(refusal != null),
            contentPadding = LargePadding,
            content = content,
        )
    }
}

/** The disabled look on a button that stays enabled, so a tap on a refused action can say why. */
fun ButtonColors.refusedIf(refused: Boolean): ButtonColors =
    if (refused) copy(containerColor = disabledContainerColor, contentColor = disabledContentColor) else this
