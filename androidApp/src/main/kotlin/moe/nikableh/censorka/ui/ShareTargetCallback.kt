package moe.nikableh.censorka.ui

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/**
 * The sender to pass to `Intent.createChooser`. Android calls it once the user picks an app, and a share sheet closed
 * with no app picked calls nothing, so [onTargetPick] is the only sign that something left the app. [name] tells
 * the senders of different screens apart.
 */
@Composable
fun rememberShareTargetCallback(
    name: String,
    onTargetPick: () -> Unit,
): IntentSender {
    val context = LocalContext.current
    val currentOnTargetPick by rememberUpdatedState(onTargetPick)
    val action = "${context.packageName}.$name"
    DisposableEffect(context, action) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    currentOnTargetPick()
                }
            }
        // The share sheet sends through this app's own PendingIntent, so a receiver no other app can reach still gets it
        context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return remember(context, action) {
        // Mutable, since Android adds the chosen app to the intent before it sends it
        PendingIntent
            .getBroadcast(
                context,
                0,
                Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ).intentSender
    }
}
