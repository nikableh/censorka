package moe.nikableh.censorka.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.EndWrapRow
import moe.nikableh.censorka.ui.editor.TemplateOffer
import moe.nikableh.censorka.ui.editor.TemplateReview

/** Frame 22. A tap on the name opens the picker, Apply adds the template's layers and the cross hides the chip. */
@Composable
fun TemplateOfferStrip(
    offer: TemplateOffer,
    actions: TemplateActions,
    modifier: Modifier = Modifier,
) {
    TemplateStrip(
        modifier = modifier,
        text = {
            Column(
                modifier =
                    Modifier
                        .heightIn(min = Sizes.control)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.template_offer_open, offer.name),
                            onClick = actions.onTemplatesClick,
                        ),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(text = offer.name, style = MaterialTheme.typography.labelLargeEmphasized)
                Text(
                    text = stringResource(R.string.template_offer_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        buttons = {
            Button(
                onClick = { actions.onApplyClick(offer.templateId) },
                modifier = Modifier.height(Sizes.control),
                contentPadding = PaddingValues(horizontal = Spacing.s20),
            ) {
                Text(text = stringResource(R.string.template_apply), style = MaterialTheme.typography.labelLargeEmphasized)
            }
            IconButton(onClick = actions.onOfferDismiss, modifier = Modifier.size(Sizes.control)) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.action_dismiss),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(IconSizes.small),
                )
            }
        },
    )
}

/** Frame 23. Undo takes every layer of the template away in one step, Done keeps them and drops the dashed outlines. */
@Composable
fun TemplateReviewStrip(
    review: TemplateReview,
    actions: TemplateActions,
    modifier: Modifier = Modifier,
) {
    TemplateStrip(
        modifier = modifier,
        text = {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(
                    text = stringResource(R.string.template_applied, review.templateName),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
                Text(
                    text = pluralStringResource(R.plurals.template_check, review.layerCount, review.layerCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        buttons = {
            TextButton(
                onClick = actions.onReviewUndoClick,
                modifier = Modifier.height(Sizes.control),
                contentPadding = PaddingValues(horizontal = Spacing.s12),
            ) {
                Text(
                    text = stringResource(R.string.editor_undo),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Button(
                onClick = actions.onReviewDoneClick,
                modifier = Modifier.height(Sizes.control),
                contentPadding = PaddingValues(horizontal = Spacing.s20),
            ) {
                Text(text = stringResource(R.string.action_done), style = MaterialTheme.typography.labelLargeEmphasized)
            }
        },
    )
}

/**
 * The 56 dp strip of frames 22 and 23, `components.strip` at its template offer height. Frame 22 pads it 14 and 6
 * rather than the token's 20 and 8, and the frame wins. When the text would not fit on one line beside the buttons,
 * the buttons go under it and the strip grows, so a long name or language is never cut.
 */
@Composable
private fun TemplateStrip(
    text: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    buttons: @Composable RowScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = Elevations.level4,
        border = if (CensorkaTheme.colors.isDark) null else BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        EndWrapRow(
            gap = Spacing.s10,
            lineGap = Spacing.s4,
            modifier =
                Modifier
                    .heightIn(
                        min = Sizes.row,
                    ).padding(start = Spacing.s14, end = Spacing.s6, top = Spacing.s6, bottom = Spacing.s6),
            lead = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s10)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_template),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(IconSizes.medium),
                    )
                    text()
                }
            },
            trail = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s10),
                    content = buttons,
                )
            },
        )
    }
}
