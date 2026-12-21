package moe.nikableh.censorka

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.animation.LinearInterpolator
import android.window.SplashScreenView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.shell.CensorkaNavigation
import moe.nikableh.censorka.shell.OutsideRequest
import moe.nikableh.censorka.shell.outsideRequest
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
            app.dispatchers.compute,
        )
    }

    /**
     * A request from another app waiting for the start screen to take it. Cleared once taken, so it runs only once.
     * Saved with the activity, since an editor whose draft cannot be deleted keeps it waiting.
     */
    private val outsideRequest = MutableStateFlow<OutsideRequest?>(null)

    // The app is already in focus and running under the splash the system has handed over
    private val splashShowing = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        letSplashAnimationFinish()
        // A recreated activity still holds the launching intent, and importing it again would replace the draft. A
        // request still waiting for the editor to close comes back from the saved state instead
        val waiting = savedInstanceState?.let { OutsideRequest.decode(it.getString(OUTSIDE_REQUEST)) }
        outsideRequest.value = if (savedInstanceState == null) intent.outsideRequest() else waiting
        setThemedContent(shell.uiState, viewModelFactory) {
            val request by outsideRequest.collectAsStateWithLifecycle()
            val splash by splashShowing.collectAsStateWithLifecycle()
            CensorkaNavigation(
                outsideRequest = request,
                onOutsideRequestTake = { outsideRequest.value = null },
                previewRendering = previewRendering,
                splashShowing = splash,
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(OUTSIDE_REQUEST, outsideRequest.value?.encode())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.outsideRequest()?.let { outsideRequest.value = it }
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
            splashShowing.value = true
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
                            override fun onAnimationEnd(animation: Animator) {
                                view.remove()
                                splashShowing.value = false
                            }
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

private const val OUTSIDE_REQUEST = "outsideRequest"
