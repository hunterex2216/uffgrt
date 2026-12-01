package ai.aiduber.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ai.antigem.data.receiver.TermuxOpenReceiver as CoreOpenReceiver

/**
 * Relocated ai.aiduber.app.TermuxOpenReceiver component for shell scripts (e.g. termux-open, xdg-open)
 * rewritten byte-for-byte from com.termux to ai.aiduber.
 */
class TermuxOpenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        CoreOpenReceiver.handleOpen(context, intent)
    }
}
