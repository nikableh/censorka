package moe.nikableh.censorka.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import moe.nikableh.censorka.CensorkaApplication
import moe.nikableh.censorka.shell.setThemedContent
import moe.nikableh.censorka.ui.shell.ShellViewModel

/**
 * Settings as the system's App info page opens it, through `ACTION_APPLICATION_PREFERENCES`. It runs in the caller's
 * task, so back and the top bar's arrow both return there.
 */
class SettingsActivity : ComponentActivity() {
    private val viewModelFactory by lazy { (application as CensorkaApplication).graph.metroViewModelFactory }
    private val shell: ShellViewModel by viewModels { viewModelFactory }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setThemedContent(shell.uiState, viewModelFactory) {
            SettingsRoute(onBack = ::finish)
        }
    }
}
