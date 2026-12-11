package moe.nikableh.censorka.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage

@Composable
fun UserMessage.text(): String =
    when (key) {
        MessageKey.SettingsNotSaved -> stringResource(R.string.message_settings_not_saved)
        MessageKey.CommitCopied -> stringResource(R.string.message_commit_copied, *args.toTypedArray())
        MessageKey.DraftNotDeleted -> stringResource(R.string.message_draft_not_deleted)
        MessageKey.DraftNotSaved -> stringResource(R.string.message_draft_not_saved)
        MessageKey.ImageNotOpened -> stringResource(R.string.message_image_not_opened)
        MessageKey.ImageNotSupported -> stringResource(R.string.message_image_not_supported)
    }

/** Shows [message] once and calls [onConsume] when it has gone. Sticky messages wait for a dismiss. */
@Composable
fun MessageEffect(
    message: UserMessage?,
    hostState: SnackbarHostState,
    onConsume: () -> Unit,
) {
    val text = message?.text()
    val currentOnConsume by rememberUpdatedState(onConsume)
    LaunchedEffect(message) {
        if (message == null || text == null) return@LaunchedEffect
        val sticky = message.kind == MessageKind.Sticky
        hostState.showSnackbar(
            message = text,
            withDismissAction = sticky,
            duration = if (sticky) SnackbarDuration.Indefinite else SnackbarDuration.Short,
        )
        currentOnConsume()
    }
}

/**
 * `components.snackbar`, 20 dp from the sides and 100 dp from the bottom. Built from the content
 * overload, because the SnackbarData one adds its own 12 dp margin.
 */
@Composable
fun MessageHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.padding(start = Layout.pageMargin, end = Layout.pageMargin, bottom = Layout.snackbarBottomOffset),
    ) { data ->
        Snackbar(
            shape = MaterialTheme.shapes.small,
            dismissAction =
                if (data.visuals.withDismissAction) {
                    {
                        IconButton(onClick = data::dismiss) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = stringResource(R.string.action_dismiss),
                                modifier = Modifier.size(IconSizes.large),
                            )
                        }
                    }
                } else {
                    null
                },
        ) {
            Text(text = data.visuals.message)
        }
    }
}
