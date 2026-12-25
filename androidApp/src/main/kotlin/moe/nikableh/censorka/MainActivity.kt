package moe.nikableh.censorka

import android.content.Intent
import android.os.Bundle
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
import moe.nikableh.censorka.ui.shell.ShellViewModel

class MainActivity : ComponentActivity() {
    private val viewModelFactory by lazy { (application as CensorkaApplication).graph.metroViewModelFactory }
    private val shell: ShellViewModel by viewModels { viewModelFactory }
    private val previewRendering by lazy {
        val app = application as CensorkaApplication
        PreviewRendering(
            app.graph.redactionRenderer,
            app.graph.sourceSamplers,
            app.graph.textPainter,
            app.photoDecoder,
            app.dispatchers.compute,
        )
    }

    /**
     * A request from another app waiting for the start screen to take it. Cleared once taken, so it runs only once.
     * Saved with the activity, since an editor whose draft cannot be deleted keeps it waiting.
     */
    private val outsideRequest = MutableStateFlow<OutsideRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A recreated activity still holds the launching intent, and importing it again would add a second draft. A
        // request still waiting for the editor to close comes back from the saved state instead
        val waiting = savedInstanceState?.let { OutsideRequest.decode(it.getString(OUTSIDE_REQUEST)) }
        outsideRequest.value = if (savedInstanceState == null) intent.outsideRequest() else waiting
        setThemedContent(shell.uiState, viewModelFactory) {
            val request by outsideRequest.collectAsStateWithLifecycle()
            CensorkaNavigation(
                outsideRequest = request,
                onOutsideRequestTake = { outsideRequest.value = null },
                previewRendering = previewRendering,
                fonts = (application as CensorkaApplication).fonts,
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
}

private const val OUTSIDE_REQUEST = "outsideRequest"
