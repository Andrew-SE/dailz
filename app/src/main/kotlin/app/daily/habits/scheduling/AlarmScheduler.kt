package app.daily.habits.scheduling

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import app.daily.habits.MainActivity
import app.daily.habits.data.DeviceStore
import app.daily.habits.extreme.ExtremeAlarmReceiver
import app.daily.core.extreme.SessionRules
import app.daily.habits.extreme.ExtremeSession
import app.daily.habits.extreme.VolumeGuard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Schedules the extreme trigger so it fires with the app killed, the phone asleep, and after a reboot. */
object AlarmScheduler {
    private const val REQUEST_FIRE = 1001
    private const val REQUEST_SHOW = 1002

    /** A trigger missed by less than this (phone was off) still fires once the phone is back on. */
    private const val MISSED_GRACE_MS = 2 * 60 * 60 * 1000L
    private const val CATCH_UP_DELAY_MS = 5_000L

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager(context).canScheduleExactAlarms()

    fun scheduleExtreme(context: Context, triggerAtMillis: Long) {
        val store = DeviceStore(context)
        store.pendingExtremeAt = triggerAtMillis
        val at = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(triggerAtMillis))
        if (canScheduleExact(context)) {
            // setAlarmClock is the one alarm type that is exempt from Doze and may start a foreground service.
            val info = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent(context))
            alarmManager(context).setAlarmClock(info, fireIntent(context))
            store.log("scheduler: alarm clock set for $at")
        } else {
            alarmManager(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, fireIntent(context))
            store.log("scheduler: exact alarms not permitted, inexact fallback for $at")
        }
    }

    fun cancelExtreme(context: Context) {
        alarmManager(context).cancel(fireIntent(context))
        DeviceStore(context).apply {
            pendingExtremeAt = 0
            log("scheduler: cancelled")
        }
    }

    /** Alarms do not survive a reboot or a force-stop, so they are rebuilt from the stored trigger time. */
    fun rescheduleFromStore(context: Context, reason: String) {
        val store = DeviceStore(context)
        val at = store.pendingExtremeAt
        val now = System.currentTimeMillis()
        if (store.ringing && !ExtremeSession.state.value.active) {
            if (SessionRules.isStillOwed(store.ringingSince, now)) {
                // The session was cut off mid-ring (reboot, update, crash). The task is still owed.
                store.log("reschedule ($reason): unfinished session, resuming")
                scheduleExtreme(context, now + CATCH_UP_DELAY_MS)
                return
            }
            // Ended long ago by a force-stop or a dead battery: it must not start screaming days later.
            store.log("reschedule ($reason): stale session dropped")
            store.ringingSince = 0
        }
        // A session that died without cleaning up leaves the alarm volume at maximum.
        if (!store.ringing && store.savedAlarmVolume >= 0) VolumeGuard(context, store).restore()
        when {
            at == 0L -> store.log("reschedule ($reason): nothing pending")
            at > now -> {
                store.log("reschedule ($reason): restoring")
                scheduleExtreme(context, at)
            }
            now - at <= MISSED_GRACE_MS -> {
                // Goes back through the alarm path on purpose: a boot receiver must not start audio itself.
                store.log("reschedule ($reason): missed while off, firing shortly")
                scheduleExtreme(context, now + CATCH_UP_DELAY_MS)
            }
            else -> {
                store.pendingExtremeAt = 0
                store.log("reschedule ($reason): missed long ago, dropped")
            }
        }
    }

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun fireIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_FIRE,
        Intent(context, ExtremeAlarmReceiver::class.java).setAction(ExtremeAlarmReceiver.ACTION_FIRE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Opened when the user taps the upcoming-alarm indicator the system shows. */
    private fun showIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_SHOW,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
