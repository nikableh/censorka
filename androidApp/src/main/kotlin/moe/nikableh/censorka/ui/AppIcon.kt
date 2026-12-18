package moe.nikableh.censorka.ui

import android.graphics.drawable.AnimatedVectorDrawable
import android.view.View
import android.widget.ImageView
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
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
    Box(
        modifier =
            modifier.size(size).pointerInput(icon) {
                detectTapGestures { if (!icon.isRunning) icon.start() }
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
