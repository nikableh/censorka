package moe.nikableh.censorka

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.animation.LinearInterpolator
import android.window.SplashScreenView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.render.AndroidMaskRasterizer
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.shell.CensorkaNavigation
import moe.nikableh.censorka.shell.setThemedContent
import moe.nikableh.censorka.theme.SplashMotion
import moe.nikableh.censorka.ui.shell.ShellViewModel
import java.time.Duration
import java.time.Instant

class MainActivity : ComponentActivity() {
    private val viewModelFactory by lazy { (application as CensorkaApplication).graph.metroViewModelFactory }
    private val shell: ShellViewModel by viewModels { viewModelFactory }
    private val previewRendering by lazy {
        val app = application as CensorkaApplication
        PreviewRendering(
            app.graph.redactionRenderer,
            app.graph.sourceSamplers,
            app.photoDecoder,
            AndroidMaskRasterizer(),
            app.dispatchers.compute,
        )
    }

    /**
     * A shared image waiting for the start screen to take it. Cleared once taken, so it imports only once. Saved with
     * the activity, since an editor whose draft cannot be deleted keeps it waiting.
     */
    private val sharedImage = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        letSplashAnimationFinish()
        // A recreated activity still holds the launching intent, and importing it again would replace the draft. A
        // share still waiting for the editor to close comes back from the saved state instead
        if (savedInstanceState == null) takeSharedImage(intent) else sharedImage.value = savedInstanceState.getString(SHARED_IMAGE)
        setThemedContent(shell.uiState, viewModelFactory) {
            val shared by sharedImage.collectAsStateWithLifecycle()
            CensorkaNavigation(
                sharedImage = shared,
                onSharedImageTake = { sharedImage.value = null },
                previewRendering = previewRendering,
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SHARED_IMAGE, sharedImage.value)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeSharedImage(intent)
    }

    /** A share, or another app asking Censorka to edit an image. Censorka never writes back to an edited image. */
    private fun takeSharedImage(intent: Intent?) {
        if (intent == null) return
        // Recents relaunches a killed task with its first intent, and a share taken back then would replace the draft
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val uri =
            when (intent.action) {
                Intent.ACTION_SEND ->
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                        ?: intent.clipData
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.uri

                Intent.ACTION_EDIT -> intent.data
                else -> return
            }
        // Only content URIs: a file URI from another app could point into this app's own storage
        if (uri?.scheme == ContentResolver.SCHEME_CONTENT) sharedImage.value = uri.toString()
    }

    // The system hands the splash over at the app's first frame, which can come before the 860 ms icon animation ends,
    // and then the scribble is never finished. The icon's own clock says how much is left. The icon goes before the background, so
    // it never shows over the start screen's art.
    private fun letSplashAnimationFinish() {
        splashScreen.setOnExitAnimationListener { view ->
            if (!ValueAnimator.areAnimatorsEnabled()) {
                view.remove()
                return@setOnExitAnimationListener
            }
            val icon = view.iconView
            val exit =
                ValueAnimator.ofInt(0, SplashMotion.TOTAL_MILLIS).apply {
                    duration = SplashMotion.TOTAL_MILLIS.toLong()
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        val elapsed = (it.animatedValue as Int).toLong()
                        icon?.alpha = SplashMotion.iconAlpha(elapsed)
                        // Set after the icon: this setter multiplies the icon surface's alpha by the view's
                        view.alpha = SplashMotion.splashAlpha(elapsed)
                    }
                    addListener(
                        object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) = view.remove()
                        },
                    )
                }
            view.postDelayed({ exit.start() }, iconTimeLeft(view))
        }
    }

    private fun iconTimeLeft(view: SplashScreenView): Long {
        val start: Instant = view.iconAnimationStart ?: return 0L
        val length: Duration = view.iconAnimationDuration ?: return 0L
        // The icon runs on the system's animator scale, which the reported length leaves out
        val end = start.plusMillis((length.toMillis() * ValueAnimator.getDurationScale()).toLong())
        return Duration.between(Instant.now(), end).toMillis().coerceAtLeast(0L)
    }
}

private const val SHARED_IMAGE = "sharedImage"
