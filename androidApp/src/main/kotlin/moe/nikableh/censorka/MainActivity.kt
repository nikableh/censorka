package moe.nikableh.censorka

import android.app.UiModeManager
import android.graphics.Color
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
import moe.nikableh.censorka.domain.settings.ThemeMode
import moe.nikableh.censorka.shell.CensorkaNavigation
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.shell.ShellViewModel

class MainActivity : ComponentActivity() {
    private val viewModelFactory by lazy { (application as CensorkaApplication).graph.metroViewModelFactory }
    private val shell: ShellViewModel by viewModels { viewModelFactory }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        holdFirstFrameUntilThemeLoads()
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
                    CensorkaNavigation()
                }
            }
        }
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
