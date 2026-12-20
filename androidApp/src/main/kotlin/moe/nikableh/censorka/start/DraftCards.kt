package moe.nikableh.censorka.start

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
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
import moe.nikableh.censorka.ui.start.DraftCard
import moe.nikableh.censorka.ui.start.SharedImageCard

private val OutlinedPadding = PaddingValues(horizontal = Spacing.s20)
private val IconPadding = PaddingValues(start = Spacing.s14, end = Spacing.s20)

/** `components.startCard`, frames 15 and 29. */
@Composable
fun DraftCardView(
    card: DraftCard,
    thumbnail: ImageBitmap?,
    onRestoreClick: () -> Unit,
    onDiscardClick: () -> Unit,
    onDismissDamagedClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (card) {
        is DraftCard.Restore -> {
            StartCard(
                lead = { RestoreThumbnail(thumbnail) },
                title = stringResource(R.string.start_restore_title),
                body = pluralStringResource(R.plurals.start_restore_layers, card.layerCount, card.layerCount),
                meta = stringResource(R.string.start_restore_meta),
                modifier = modifier,
            ) {
                CardOutlinedButton(stringResource(R.string.action_discard), onDiscardClick)
                Button(
                    onClick = onRestoreClick,
                    modifier = Modifier.heightIn(min = Sizes.control),
                    contentPadding = IconPadding,
                ) {
                    Icon(painterResource(R.drawable.ic_history), contentDescription = null, modifier = Modifier.size(IconSizes.small))
                    Spacer(Modifier.width(Spacing.s8))
                    ButtonLabel(stringResource(R.string.action_restore))
                }
            }
        }

        DraftCard.Damaged -> {
            StartCard(
                lead = {
                    LeadTile(
                        icon = R.drawable.ic_warning,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                title = stringResource(R.string.start_damaged_title),
                body = stringResource(R.string.start_damaged_body),
                meta = null,
                modifier = modifier,
            ) {
                CardOutlinedButton(stringResource(R.string.action_dismiss), onDismissDamagedClick)
            }
        }
    }
}

/** A shared image waiting above the restore card. Its Open goes unavailable with Open image while an image opens. */
@Composable
fun SharedImageCardView(
    card: SharedImageCard,
    openEnabled: Boolean,
    onNotNowClick: () -> Unit,
    onOpenClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StartCard(
        lead = { LeadTile(icon = R.drawable.ic_image, tint = MaterialTheme.colorScheme.primary) },
        title = stringResource(R.string.start_shared_title),
        body = stringResource(if (card.replacesDraft) R.string.start_shared_body_replaces else R.string.start_shared_body),
        meta = null,
        modifier = modifier,
    ) {
        CardOutlinedButton(stringResource(R.string.action_not_now), onNotNowClick)
        Button(
            onClick = onOpenClick,
            enabled = openEnabled,
            modifier = Modifier.heightIn(min = Sizes.control),
            contentPadding = OutlinedPadding,
        ) {
            ButtonLabel(stringResource(if (card.replacesDraft) R.string.action_discard_and_open else R.string.action_open))
        }
    }
}

/** Frame 28, the offer to share the report of the last crash. */
@Composable
fun CrashCardView(
    onNotNowClick: () -> Unit,
    onShareClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StartCard(
        lead = { LeadTile(icon = R.drawable.ic_warning, tint = MaterialTheme.colorScheme.error) },
        title = stringResource(R.string.start_crash_title),
        body = stringResource(R.string.start_crash_body),
        meta = null,
        modifier = modifier,
    ) {
        CardOutlinedButton(stringResource(R.string.action_not_now), onNotNowClick)
        Button(
            onClick = onShareClick,
            modifier = Modifier.heightIn(min = Sizes.control),
            contentPadding = IconPadding,
        ) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = null, modifier = Modifier.size(IconSizes.small))
            Spacer(Modifier.width(Spacing.s8))
            ButtonLabel(stringResource(R.string.action_share_report))
        }
    }
}

@Composable
private fun StartCard(
    lead: @Composable () -> Unit,
    title: String,
    body: String,
    meta: String?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit,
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
                lead()
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(text = body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (meta != null) {
                        Text(text = meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
                content = actions,
            )
        }
    }
}

/** `components.button` outlined: a hairline in `outline` and the card's ink, where Material defaults to `outlineVariant`. */
@Composable
private fun CardOutlinedButton(
    text: String,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = Sizes.control),
        border = BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = OutlinedPadding,
    ) { ButtonLabel(text) }
}

@Composable
private fun ButtonLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelLargeEmphasized)
}

@Composable
private fun LeadTile(
    @DrawableRes icon: Int,
    tint: Color,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.size(ComponentSizes.startCardLead),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(IconSizes.large))
        }
    }
}

// Until the draft has been decoded and rendered the slot keeps its size with an icon
@Composable
private fun RestoreThumbnail(thumbnail: ImageBitmap?) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.size(width = ComponentSizes.startCardLead, height = ComponentSizes.startCardThumbnailHeight),
    ) {
        if (thumbnail != null) {
            Image(bitmap = thumbnail, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopStart)
            return@Surface
        }
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_image),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(IconSizes.large),
            )
        }
    }
}

@Preview(widthDp = 358)
@Composable
private fun RestoreCardPreview() {
    CensorkaTheme(darkTheme = false) {
        DraftCardView(
            DraftCard.Restore(layerCount = 3),
            thumbnail = null,
            onRestoreClick = {},
            onDiscardClick = {},
            onDismissDamagedClick = {},
        )
    }
}

@Preview(widthDp = 358)
@Composable
private fun RestoreCardDarkPreview() {
    CensorkaTheme(darkTheme = true) {
        DraftCardView(
            DraftCard.Restore(layerCount = 3),
            thumbnail = null,
            onRestoreClick = {},
            onDiscardClick = {},
            onDismissDamagedClick = {},
        )
    }
}

@Preview(widthDp = 358)
@Composable
private fun DamagedCardPreview() {
    CensorkaTheme(darkTheme = false) {
        DraftCardView(DraftCard.Damaged, thumbnail = null, onRestoreClick = {}, onDiscardClick = {}, onDismissDamagedClick = {})
    }
}

@Preview(widthDp = 358)
@Composable
private fun DamagedCardDarkPreview() {
    CensorkaTheme(darkTheme = true) {
        DraftCardView(DraftCard.Damaged, thumbnail = null, onRestoreClick = {}, onDiscardClick = {}, onDismissDamagedClick = {})
    }
}

@Preview(widthDp = 358)
@Composable
private fun CrashCardPreview() {
    CensorkaTheme(darkTheme = false) {
        CrashCardView(onNotNowClick = {}, onShareClick = {})
    }
}

@Preview(widthDp = 358)
@Composable
private fun CrashCardDarkPreview() {
    CensorkaTheme(darkTheme = true) {
        CrashCardView(onNotNowClick = {}, onShareClick = {})
    }
}
