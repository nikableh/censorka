package moe.nikableh.censorka.start

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes

/** `components.startCard`, frame 28: the offer to share the report of the last crash. */
@Composable
fun CrashCard(
    onNotNowClick: () -> Unit,
    onShareClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(Spacing.s16),
            verticalArrangement = Arrangement.spacedBy(Spacing.s12),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s16)) {
                LeadTile(icon = R.drawable.ic_warning, tint = MaterialTheme.colorScheme.error)
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
                    Text(
                        text = stringResource(R.string.start_crash_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(R.string.start_crash_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
            ) {
                NotNowButton(onNotNowClick)
                ShareButton(onShareClick)
            }
        }
    }
}

/** `components.button` outlined: a hairline in `outline` and the card's ink, where Material defaults to `outlineVariant`. */
@Composable
private fun NotNowButton(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = Sizes.control),
        border = BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(horizontal = Spacing.s20),
    ) {
        Text(text = stringResource(R.string.action_not_now), style = MaterialTheme.typography.labelLargeEmphasized)
    }
}

@Composable
private fun ShareButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.heightIn(min = Sizes.control),
        contentPadding = PaddingValues(start = Spacing.s14, end = Spacing.s20),
    ) {
        Icon(painterResource(R.drawable.ic_share), contentDescription = null, modifier = Modifier.size(IconSizes.small))
        Spacer(Modifier.width(Spacing.s8))
        Text(text = stringResource(R.string.action_share_report), style = MaterialTheme.typography.labelLargeEmphasized)
    }
}

/** The mark a start card and a damaged draft's row lead with. */
@Composable
internal fun LeadTile(
    @DrawableRes icon: Int,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.size(ComponentSizes.startCardLead),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(IconSizes.large))
        }
    }
}

@Preview(widthDp = 358)
@Composable
private fun CrashCardPreview() {
    CensorkaTheme(darkTheme = false) {
        CrashCard(onNotNowClick = {}, onShareClick = {})
    }
}

@Preview(widthDp = 358)
@Composable
private fun CrashCardDarkPreview() {
    CensorkaTheme(darkTheme = true) {
        CrashCard(onNotNowClick = {}, onShareClick = {})
    }
}
