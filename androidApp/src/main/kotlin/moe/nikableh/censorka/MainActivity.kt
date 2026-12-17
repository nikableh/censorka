package moe.nikableh.censorka

import android.animation.ValueAnimator
import android.app.UiModeManager
import android.content.ContentResolver
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.domain.settings.ThemeMode
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.shell.CensorkaNavigation
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.shell.ShellViewModel
import java.time.Duration
import java.time.Instant

class MainActivity : ComponentActivity() {
    private val viewModelFactory by lazy { (application as CensorkaApplication).graph.metroViewModelFactory }
    private val shell: ShellViewModel by viewModels { viewModelFactory }
    private val previewRendering by lazy {
        val app = application as CensorkaApplication
        PreviewRendering(app.graph.redactionRenderer, app.graph.sourceSamplers, app.photoDecoder, app.dispatchers.compute)
    }

    /** A shared image waiting for the start screen to import it. Cleared once taken, so it imports only once. */
    private val sharedImage = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        holdFirstFrameUntilThemeLoads()
        letSplashAnimationFinish()
        // A recreated activity still holds the launching intent, and importing it again would replace the draft
        if (savedInstanceState == null) takeSharedImage(intent)
        setContent {
            val state by shell.uiState.collectAsStateWithLifecycle()
            val mode = state.themeMode ?: return@setContent
            val darkTheme =
                when (mode) {
                    ThemeMode.System -> isSystemInDarkTheme()
                    ThemeMode.Light -> false
                    ThemeMode.Dark -> true
                }
            DisposableEffect(mode, darkTheme) {
                applyNightMode(mode)
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            CensorkaTheme(darkTheme = darkTheme) {
                CompositionLocalProvider(LocalMetroViewModelFactory provides viewModelFactory) {
                    val shared by sharedImage.collectAsStateWithLifecycle()
                    CensorkaNavigation(
                        sharedImage = shared,
                        onSharedImageTake = { sharedImage.value = null },
                        previewRendering = previewRendering,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeSharedImage(intent)
    }

    private fun takeSharedImage(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        // Recents relaunches a killed task with its first intent, and a share taken back then would replace the draft
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val uri =
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.uri
        // Only content URIs: a file URI from another app could point into this app's own storage
        if (uri?.scheme == ContentResolver.SCHEME_CONTENT) sharedImage.value = uri.toString()
    }

    // A first frame in the wrong theme would flash, so the splash stays up until the settings file is read.
    private fun holdFirstFrameUntilThemeLoads() {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val ready = shell.uiState.value.themeMode != null
                    if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                    return ready
                }
            },
        )
    }

    // The system drops the splash at the app's first frame, which can come before the 940 ms icon animation ends, and
    // then the bar never lands. The icon's own clock says how much is left.
    private fun letSplashAnimationFinish() {
        splashScreen.setOnExitAnimationListener { view ->
            val start: Instant? = view.iconAnimationStart
            val length: Duration? = view.iconAnimationDuration
            val left =
                if (start == null || length == null || !ValueAnimator.areAnimatorsEnabled()) {
                    0L
                } else {
                    Duration.between(Instant.now(), start.plus(length)).toMillis().coerceAtLeast(0L)
                }
            view
                .animate()
                .alpha(0f)
                .setStartDelay(left)
                .setDuration(resources.getInteger(android.R.integer.config_shortAnimTime).toLong())
                .withEndAction { view.remove() }
        }
    }

    // The system draws the next launch's splash before the app runs, so it reads the mode stored here.
    private fun applyNightMode(mode: ThemeMode) {
        val night =
            when (mode) {
                ThemeMode.System -> UiModeManager.MODE_NIGHT_AUTO
                ThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
                ThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
            }
        // No equality check: the nightMode getter reports the system setting, not this app override
        getSystemService(UiModeManager::class.java).setApplicationNightMode(night)
    }
}
