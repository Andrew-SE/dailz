package app.daily.habits.extreme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.daily.habits.data.DeviceStore

class ExtremeAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val store = DeviceStore(context)
        store.log("receiver: alarm fired")
        try {
            ExtremeService.start(context)
        } catch (e: IllegalStateException) {
            // Thrown when the system refuses a background foreground-service start (inexact fallback path).
            store.log("receiver: service start refused: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    companion object {
        const val ACTION_FIRE = "app.daily.habits.extreme.FIRE"
    }
}
