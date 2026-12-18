package moe.nikableh.censorka.ui

import android.animation.ValueAnimator
import android.graphics.drawable.AnimatedVectorDrawable
import android.view.View
import android.widget.ImageView
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R

// The launcher foreground spans 108 units and the icon shows the middle 72, so it draws at 1.5 times the box.

/** The launcher icon's page, which plays the splash motion on a tap. On the start screen and About. */
@Composable
fun AppIcon(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    val icon = remember(resources) { resources.getDrawable(R.drawable.about_icon, null) as AnimatedVectorDrawable }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    Box(
        modifier =
            modifier.size(size).pointerInput(icon, haptics) {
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
            modifier = Modifier.requiredSize(size * 1.5f),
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
