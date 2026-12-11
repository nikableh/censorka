package moe.nikableh.censorka.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.MessageEffect
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorUiState

/** The editor's two bitmaps in the output frame. [original] has no layers and shows while compare is held. */
class EditorImages(
    val original: ImageBitmap,
    val redacted: ImageBitmap,
)

/** Callbacks of the editor screen. */
data class EditorActions(
    val onCloseClick: () -> Unit = {},
    val onUndoClick: () -> Unit = {},
    val onRedoClick: () -> Unit = {},
    val onHistoryClick: () -> Unit = {},
    val onHistoryStepClick: (Int) -> Unit = {},
    val onSheetDismiss: () -> Unit = {},
    val onSnapToLayersClick: () -> Unit = {},
    val onCloseConfirm: () -> Unit = {},
    val onDialogDismiss: () -> Unit = {},
    val onUserMessageShown: () -> Unit = {},
    val onCompareChange: (Boolean) -> Unit = {},
    /** Back from the failed state, where there is no draft to close. */
    val onLeave: () -> Unit = {},
)

// Where frame 2 puts the chrome, measured from the top and bottom insets rather than the screen edges.
private val ZoomChipTop = Layout.editorZoomChipY - Layout.editorTopBarY
private val ComparePillTop = ZoomChipTop + Sizes.control + Spacing.s20
private val ImageAreaTop = ZoomChipTop + Sizes.control + Spacing.s8
private val OptionsGap = Layout.editorToolbarY - Layout.editorOptionsY - Sizes.control
private val ImageAreaBottom = Sizes.bar + OptionsGap + Sizes.control + Spacing.s8

/** Frames 2, 17, 31 and 36. Only two fingers move the view in 4.1. The tools that arrive later draw and stay inert. */
@Composable
fun EditorScreen(
    state: EditorUiState,
    images: EditorImages?,
    comparing: Boolean,
    viewState: CanvasViewState,
    actions: EditorActions,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val ready = state as? EditorUiState.Ready
    MessageEffect(message = ready?.userMessage, hostState = snackbar, onConsume = actions.onUserMessageShown)
    BoxWithConstraints(modifier = modifier.fillMaxSize().background(CensorkaTheme.colors.canvas)) {
        when (state) {
            EditorUiState.Loading -> {
                Unit
            }

            is EditorUiState.Failed -> {
                FailedContent(text = state.reason.text(), onBack = actions.onLeave)
            }

            is EditorUiState.Ready -> {
                val density = LocalDensity.current
                val direction = LocalLayoutDirection.current
                val top = WindowInsets.statusBars.getTop(density) + with(density) { ImageAreaTop.toPx() }
                val bottomInset =
                    maxOf(WindowInsets.navigationBars.getBottom(density).toFloat(), with(density) { Sizes.bottomInset.toPx() })
                val margin = with(density) { Layout.screenMargin.toPx() }
                val width = with(density) { maxWidth.toPx() }
                val height = with(density) { maxHeight.toPx() }
                val area =
                    Rect(
                        left = margin + WindowInsets.navigationBars.getLeft(density, direction),
                        top = top,
                        right = width - margin - WindowInsets.navigationBars.getRight(density, direction),
                        bottom = height - bottomInset - with(density) { ImageAreaBottom.toPx() },
                    )
                EditorCanvas(
                    image = if (comparing) images?.original else images?.redacted,
                    outputSize = outputSize(state.document.imageSize, state.document.transform),
                    area = area,
                    viewState = viewState,
                    modifier = Modifier.fillMaxSize(),
                )
                ReadyChrome(state = state, comparing = comparing, viewState = viewState, actions = actions)
                when (state.sheet) {
                    EditorSheet.History -> HistorySheet(state.history, actions.onHistoryStepClick, actions.onSheetDismiss)
                    else -> Unit
                }
                when (val dialog = state.dialog) {
                    is EditorDialog.CloseConfirm -> CloseConfirmDialog(dialog.layerCount, actions.onCloseConfirm, actions.onDialogDismiss)
                    else -> Unit
                }
            }
        }
        MessageHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun ReadyChrome(
    state: EditorUiState.Ready,
    comparing: Boolean,
    viewState: CanvasViewState,
    actions: EditorActions,
) {
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = Layout.screenMargin),
        ) {
            EditorTopBar(
                undo = state.history.undo,
                redo = state.history.redo,
                layerCount = state.layerCount,
                comparing = comparing,
                onCloseClick = actions.onCloseClick,
                onUndoClick = actions.onUndoClick,
                // History opens whenever it has a row, even with nothing left to undo, so redo steps stay reachable
                onUndoLongClick = if (state.history.rows.isNotEmpty()) actions.onHistoryClick else null,
                onRedoClick = actions.onRedoClick,
                onCompareChange = actions.onCompareChange,
            )
            Spacer(Modifier.height(ZoomChipTop - Sizes.controlLarge))
            ZoomChip(
                zoomPercent = viewState.zoomPercent,
                rotation = viewState.rotationShown,
                onClick = viewState::reset,
            )
        }
        if (comparing) {
            ComparePill(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(top = ComparePillTop),
            )
        }
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.navigationBars
                            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                            .union(WindowInsets(bottom = Sizes.bottomInset)),
                    ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OptionsGap),
        ) {
            BrushOptionsRow(
                brush = state.brush,
                snapToLayers = state.snapToLayers,
                onSnapToLayersClick = actions.onSnapToLayersClick,
                modifier = Modifier.fillMaxWidth(),
            )
            EditorToolbar(newLayerStyle = state.newLayerStyle)
        }
    }
}

@Composable
private fun FailedContent(
    text: String,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(Layout.screenMargin + Spacing.s16),
        verticalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.editor_failed_title),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onBack, modifier = Modifier.padding(top = Spacing.s16)) {
            Text(text = stringResource(R.string.action_back), style = MaterialTheme.typography.labelLargeEmphasized)
        }
    }
}
