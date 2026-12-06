package app.daily.habits.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.daily.habits.data.DeviceStore
import app.daily.habits.extreme.ExtremeSession
import app.daily.habits.extreme.VolumeGuard
import app.daily.habits.scheduling.AlarmScheduler

/**
 * Ends extreme mode without solving the task. Exists only in debug builds, as the way out when a test
 * goes wrong on a real phone:
 *
 *     adb shell am broadcast --include-stopped-packages -n app.daily.habits/.debug.DebugStopReceiver
 */
class DebugStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = DeviceStore(context)
        store.log("debug: stop requested from the computer")
        AlarmScheduler.cancelExtreme(context)
        if (ExtremeSession.state.value.active) {
            ExtremeSession.end("stopped by debug command")
        } else {
            store.ringingSince = 0
            VolumeGuard(context, store).restore()
        }
    }
}
