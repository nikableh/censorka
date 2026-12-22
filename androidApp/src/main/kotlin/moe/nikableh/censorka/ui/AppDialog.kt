package moe.nikableh.censorka.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing

/** `components.dialog`, the scrim, card and padding every dialog shares. [contentModifier] goes outside the padding. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BasicAlertDialog(onDismissRequest = onDismiss, modifier = modifier) {
        DialogScrim()
        Surface(
            modifier = Modifier.width(ComponentSizes.dialogWidth),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = Elevations.level4,
        ) {
            Column(
                modifier = contentModifier.padding(start = Spacing.s24, top = Spacing.s24, end = Spacing.s24, bottom = Spacing.s20),
                content = content,
            )
        }
    }
}

@Composable
fun DialogTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = Sizes.control),
        contentPadding = PaddingValues(horizontal = Spacing.s12),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color =
                when {
                    !enabled -> CensorkaTheme.colors.onSurfaceDisabled
                    destructive -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.primary
                },
        )
    }
}

/** Sets the dialog window's dim to the theme scrim, which differs between light and dark. */
@Composable
private fun DialogScrim() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    val alpha = CensorkaTheme.colors.scrim.alpha
    SideEffect { window?.setDimAmount(alpha) }
}
