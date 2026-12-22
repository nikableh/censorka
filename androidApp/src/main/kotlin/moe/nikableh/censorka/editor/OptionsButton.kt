package moe.nikableh.censorka.editor

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.ui.text

/**
 * The button in the brush, eraser and shape rows that opens the tool's sheet. A screen reader hears the [style] the next
 * stroke or shape gets, or that these are the eraser's options where it is null. A [raised] one floats over the image.
 */
@Composable
internal fun OptionsButton(
    style: RedactionStyle?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    raised: Boolean = false,
) {
    val description =
        if (style == null) stringResource(R.string.editor_eraser_options) else stringResource(R.string.editor_style_button, style.text())
    OptionChip(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = description },
        square = true,
        raised = raised,
    ) { Icon(painterResource(R.drawable.ic_adjust), contentDescription = null, modifier = Modifier.size(IconSizes.medium)) }
}
