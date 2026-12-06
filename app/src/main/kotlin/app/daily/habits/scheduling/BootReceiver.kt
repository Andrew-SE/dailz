package app.daily.habits.scheduling

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Rebuilds alarms after the events that drop or shift them. It only schedules: starting the service or
 * any sound from a boot broadcast is restricted on Android 15+ and silenced on Android 17.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action in HANDLED) AlarmScheduler.rescheduleFromStore(context, reason = action.substringAfterLast('.'))
    }

    private companion object {
        val HANDLED = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}
