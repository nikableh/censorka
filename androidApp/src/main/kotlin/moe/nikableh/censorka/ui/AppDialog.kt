package moe.nikableh.censorka.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing

/**
 * `components.dialog`, the scrim, card and padding every dialog shares. The card scrolls where it does not fit. With
 * [pinsActions] the content gets the window's height to share out, so that it can scroll its middle and keep its buttons in
 * view, unless the window is too low to show both a field and the buttons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    pinsActions: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    // A window that fits the system bars itself only moves for the keyboard, and leaves the buttons of a tall dialog behind it
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        properties = DialogProperties(decorFitsSystemWindows = false),
    ) {
        DialogScrim()
        // The insets reach the content less the gap around it, so it takes the whole height. Its taps are then its own to handle
        Box(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .pointerInput(Unit) { detectTapGestures { currentOnDismiss() } }
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.width(ComponentSizes.dialogWidth).pointerInput(Unit) { detectTapGestures {} },
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = Elevations.level4,
            ) {
                BoxWithConstraints {
                    val height =
                        if (pinsActions) Modifier.heightIn(max = maxHeight.coerceAtLeast(ComponentSizes.dialogPinningHeight)) else Modifier
                    Column(
                        modifier =
                            Modifier
                                .verticalScroll(rememberScrollState())
                                .then(height)
                                .padding(start = Spacing.s24, top = Spacing.s24, end = Spacing.s24, bottom = Spacing.s20),
                        content = content,
                    )
                }
            }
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
