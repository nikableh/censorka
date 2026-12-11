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

/** `components.buttonLarge`, 56 dp, filled or tonal. */
@Composable
fun LargeButton(
    text: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tonal: Boolean = false,
    enabled: Boolean = true,
) {
    val sized = modifier.fillMaxWidth().heightIn(min = Sizes.row)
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
            contentPadding = LargePadding,
            content = content,
        )
    } else {
        Button(
            onClick = onClick,
            modifier = sized,
            enabled = enabled,
            shape = CircleShape,
            contentPadding = LargePadding,
            content = content,
        )
    }
}
