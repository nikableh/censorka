package moe.nikableh.censorka.about

import android.animation.ValueAnimator
import android.graphics.drawable.AnimatedVectorDrawable
import android.view.View
import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.GroupPosition
import moe.nikableh.censorka.ui.ListRow
import moe.nikableh.censorka.ui.MessageEffect
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.PageTopBar
import moe.nikableh.censorka.ui.TrailingIcon
import moe.nikableh.censorka.ui.about.AboutUiState
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.pageWidth

const val SOURCE_URL = "https://github.com/nikableh/censorka"
const val ISSUES_URL = "$SOURCE_URL/issues"

/** Frames 44 and 44b. */
@Composable
fun AboutScreen(
    state: AboutUiState,
    onBack: () -> Unit,
    onSourceCodeClick: () -> Unit,
    onCommitClick: () -> Unit,
    onFeedbackClick: () -> Unit,
    onUserMessageConsume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val scrolled by remember { derivedStateOf { scroll.value > 0 } }
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(message = state.userMessage, hostState = snackbar, onConsume = onUserMessageConsume)
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            PageTopBar(title = stringResource(R.string.about_title), onBack = onBack, scrolled = scrolled)
        },
        snackbarHost = { MessageHost(snackbar) },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .padding(padding)
                    .verticalScroll(scroll)
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).union(WindowInsets(bottom = Sizes.bottomInset)),
                    ).pageWidth(WindowInsets.barsAndCutout)
                    .padding(start = Layout.screenMargin, end = Layout.screenMargin, top = Spacing.s24),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIcon()
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = Spacing.s16).semantics { heading() },
            )
            Text(
                text = stringResource(R.string.about_version, state.versionName),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.about_tagline),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.s12, start = Spacing.s16, end = Spacing.s16),
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.s28),
                verticalArrangement = Arrangement.spacedBy(Spacing.s2),
            ) {
                ListRow(
                    title = stringResource(R.string.about_source_code),
                    supporting = SOURCE_URL.removePrefix("https://"),
                    leadingIcon = R.drawable.ic_code,
                    position = GroupPosition.First,
                    interactionModifier = Modifier.clickable(onClick = onSourceCodeClick),
                ) { TrailingIcon(R.drawable.ic_open_in_new) }
                ListRow(
                    title = stringResource(R.string.about_commit),
                    supporting = state.commit,
                    supportingStyle = CensorkaTheme.extras.monoMedium,
                    leadingIcon = R.drawable.ic_commit,
                    position = GroupPosition.Middle,
                    interactionModifier = Modifier.clickable(onClick = onCommitClick),
                ) { TrailingIcon(R.drawable.ic_content_copy) }
                ListRow(
                    title = stringResource(R.string.about_send_feedback),
                    supporting = stringResource(R.string.about_send_feedback_supporting),
                    leadingIcon = R.drawable.ic_feedback,
                    position = GroupPosition.Last,
                    interactionModifier = Modifier.clickable(onClick = onFeedbackClick),
                ) { TrailingIcon(R.drawable.ic_open_in_new) }
            }
            Text(
                text = stringResource(R.string.about_copyright),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.s24),
            )
        }
    }
}

// The launcher foreground spans 108 units and the icon shows the middle 72, so it draws at 1.5 times the box.
@Composable
private fun AppIcon() {
    val resources = LocalResources.current
    val icon = remember(resources) { resources.getDrawable(R.drawable.about_icon, null) as AnimatedVectorDrawable }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    Box(
        modifier =
            Modifier.size(ComponentSizes.aboutIcon).pointerInput(icon, haptics) {
                detectTapGestures {
                    if (!icon.isRunning) {
                        icon.start()
                        scope.launch { playIconBeats(haptics) }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // The platform player, as for the splash, so the motion they share plays the same and needs no new library
        AndroidView(
            factory = { ImageView(it).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } },
            modifier = Modifier.requiredSize(ComponentSizes.aboutIcon * 1.5f),
            update = { it.setImageDrawable(icon) },
        )
    }
}

/** When about_icon.xml's page bounces back from its smallest pose, with the old scribble gone. */
internal const val ICON_BOUNCE_MILLIS = 260L

/** When about_icon.xml's new scribble starts to draw. */
internal const val ICON_DRAW_START_MILLIS = 740L

/** When about_icon.xml's new scribble is fully drawn. */
internal const val ICON_DRAW_END_MILLIS = 1120L

// The drawable runs on the system's animator scale, so the beats follow it. At 0 it jumps to its end and there is no beat to feel.
private suspend fun playIconBeats(haptics: HapticFeedback) {
    val scale = ValueAnimator.getDurationScale()
    if (scale == 0f) return
    delay((ICON_BOUNCE_MILLIS * scale).toLong())
    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    delay(((ICON_DRAW_START_MILLIS - ICON_BOUNCE_MILLIS) * scale).toLong())
    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
    delay(((ICON_DRAW_END_MILLIS - ICON_DRAW_START_MILLIS) * scale).toLong())
    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun AboutScreenPreview() {
    CensorkaTheme(darkTheme = false) {
        AboutScreen(
            state = AboutUiState(versionName = "1.0.0", commit = "3f9c2a1e"),
            onBack = {},
            onSourceCodeClick = {},
            onCommitClick = {},
            onFeedbackClick = {},
            onUserMessageConsume = {},
        )
    }
}
