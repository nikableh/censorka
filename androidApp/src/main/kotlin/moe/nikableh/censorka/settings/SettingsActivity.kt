package moe.nikableh.censorka.settings

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import moe.nikableh.censorka.CensorkaApplication
import moe.nikableh.censorka.MainActivity
import moe.nikableh.censorka.shell.setThemedContent
import moe.nikableh.censorka.ui.shell.ShellViewModel

/**
 * Settings as the system's App info page opens it, through `ACTION_APPLICATION_PREFERENCES`. It runs in the caller's
 * task, so back returns there. The top bar's arrow is Up, which never leaves the app: it opens Censorka in its own
 * task on Settings above Start, the synthetic back stack of Google's deep link guidance.
 */
class SettingsActivity : ComponentActivity() {
    private val viewModelFactory by lazy { (application as CensorkaApplication).graph.metroViewModelFactory }
    private val shell: ShellViewModel by viewModels { viewModelFactory }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setThemedContent(shell.uiState, viewModelFactory) {
            SettingsRoute(onBack = ::navigateUp)
        }
    }

    private fun navigateUp() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .setAction(Intent.ACTION_APPLICATION_PREFERENCES)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        finish()
    }
}
