package moe.nikableh.censorka.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.ui.start.StartUiState

@Composable
fun StartScreen(
    state: StartUiState,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                text =
                    stringResource(
                        if (state.showPasteImage) R.string.start_clipboard_image else R.string.start_clipboard_empty,
                    ),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

private class StartUiStateProvider : PreviewParameterProvider<StartUiState> {
    override val values = sequenceOf(StartUiState(showPasteImage = false), StartUiState(showPasteImage = true))
}

@Preview
@Composable
private fun StartScreenPreview(
    @PreviewParameter(StartUiStateProvider::class) state: StartUiState,
) {
    MaterialTheme {
        StartScreen(state = state)
    }
}
