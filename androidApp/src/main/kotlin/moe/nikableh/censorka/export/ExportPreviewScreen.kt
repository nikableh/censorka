package moe.nikableh.censorka.export

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import moe.nikableh.censorka.R
import moe.nikableh.censorka.editor.ComparePill
import moe.nikableh.censorka.editor.OriginalButton
import moe.nikableh.censorka.render.ViewerPicture
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.export.ExportPreviewUiState
import moe.nikableh.censorka.ui.export.PreviewImage
import moe.nikableh.censorka.ui.text

/** What the route made of one side's encoded file. */
sealed interface PreviewPicture {
    data object Loading : PreviewPicture

    /** The file is there but does not decode. */
    data object Unreadable : PreviewPicture

    data class Shown(
        val picture: ViewerPicture,
    ) : PreviewPicture
}

data class ExportPreviewActions(
    val onCompareChange: (Boolean) -> Unit = {},
    val onClose: () -> Unit = {},
)

/**
 * Export's full screen preview (DraftExportViewer): the image fitted on black under a shade with Close, the file name and
 * what the side shows, and the editor's Original button at the bottom centre. The Result shows unless [comparing], which
 * is the Original button held, and the editor's Original pill above the button marks the original meanwhile. A tap on
 * the image hides the controls. Black in both themes, so it takes the dark roles.
 */
@Composable
fun ExportPreviewScreen(
    state: ExportPreviewUiState,
    fileName: String,
    comparing: Boolean,
    result: PreviewPicture,
    original: PreviewPicture,
    actions: ExportPreviewActions,
    modifier: Modifier = Modifier,
    zoom: ViewerZoomState = rememberViewerZoomState(),
) {
    CensorkaTheme(darkTheme = true) {
        var controls by rememberSaveable { mutableStateOf(true) }
        val overlay = CensorkaTheme.colors.overlay
        val onResult = !comparing
        val image = if (onResult) state.result else state.original
        val picture = if (onResult) result else original
        val detail =
            when {
                !onResult -> stringResource(R.string.preview_original_detail)
                image is PreviewImage.Ready -> stringResource(R.string.preview_result_detail, image.width, image.height)
                else -> stringResource(R.string.preview_result_pending)
            }
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(overlay.backdrop, alpha = zoom.backdropAlpha) }
                    // Export stays under the black while a side encodes, and must not take its touches
                    .pointerInput(Unit) {},
        ) {
            val shown = (picture as? PreviewPicture.Shown)?.picture
            if (image is PreviewImage.Ready && shown != null) {
                val side = stringResource(if (onResult) R.string.preview_result else R.string.editor_original)
                ViewerImage(
                    picture = shown,
                    zoom = zoom,
                    label = "$side. $detail",
                    tapLabel = stringResource(if (controls) R.string.preview_hide_controls else R.string.preview_show_controls),
                    onTap = { controls = !controls },
                    onClose = actions.onClose,
                )
            } else {
                PreviewStatus(image, picture, onResult, Modifier.align(Alignment.Center))
            }
            AnimatedVisibility(visible = controls, modifier = Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                PreviewTopBar(fileName, detail, actions.onClose)
            }
            AnimatedVisibility(visible = controls, modifier = Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                Column(
                    modifier =
                        Modifier
                            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets(bottom = Sizes.bottomInset)))
                            .padding(bottom = Spacing.s16),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.s8),
                ) {
                    // Above the button, since the finger holding it covers the button itself
                    if (comparing) ComparePill()
                    OriginalButton(comparing, actions.onCompareChange)
                }
            }
        }
    }
}

/** Close, then the name and its line, over a shade that keeps them readable on any picture. */
@Composable
private fun PreviewTopBar(
    fileName: String,
    detail: String,
    onClose: () -> Unit,
) {
    val overlay = CensorkaTheme.colors.overlay
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(overlay.shade, Color.Transparent)))
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                // The shade runs on below the text and lets touches through to the picture there
                .padding(bottom = Spacing.s32 + Spacing.s24)
                // Touches between the controls would reach the picture and hide them
                .pointerInput(Unit) {},
        verticalArrangement = Arrangement.spacedBy(Spacing.s8),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = Spacing.s4, end = Layout.screenMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.action_close),
                    tint = overlay.paper,
                    modifier = Modifier.size(IconSizes.large),
                )
            }
        }
        Column(
            modifier = Modifier.padding(horizontal = Layout.screenMargin),
            verticalArrangement = Arrangement.spacedBy(Spacing.s2),
        ) {
            Text(
                text = fileName,
                style = CensorkaTheme.extras.monoLarge,
                color = overlay.paper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(text = detail, style = CensorkaTheme.extras.bodyCompact, color = overlay.paperStrong)
        }
    }
}

/** Progress while the side encodes or decodes, and the reason when it cannot show. */
@Composable
private fun PreviewStatus(
    image: PreviewImage,
    picture: PreviewPicture,
    onResult: Boolean,
    modifier: Modifier = Modifier,
) {
    val overlay = CensorkaTheme.colors.overlay
    Column(
        modifier = modifier.padding(Layout.pageMargin),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s16),
    ) {
        val style = MaterialTheme.typography.titleMedium
        when {
            image is PreviewImage.Failed -> {
                Text(
                    text = "${stringResource(R.string.preview_failed)} ${image.reason.text()}",
                    style = style,
                    color = overlay.paper,
                    textAlign = TextAlign.Center,
                )
            }

            image is PreviewImage.Ready && picture == PreviewPicture.Unreadable -> {
                Text(text = stringResource(R.string.preview_unreadable), style = style, color = overlay.paper, textAlign = TextAlign.Center)
            }

            else -> {
                CircularProgressIndicator(color = overlay.paper, strokeWidth = Strokes.thick)
                Text(
                    text = stringResource(if (onResult) R.string.preview_encoding else R.string.preview_preparing_original),
                    style = style,
                    color = overlay.paperStrong,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
