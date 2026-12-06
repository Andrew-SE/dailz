package app.daily.habits.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The little state the alarm path needs before the phone is first unlocked after a reboot (Direct Boot).
 * It lives in device-protected storage; the main database is unreadable until that first unlock.
 */
class DeviceStore(context: Context) {
    private val prefs: SharedPreferences =
        context.deviceProtected().getSharedPreferences("device_state", Context.MODE_PRIVATE)

    /** Wall-clock millis of the next extreme trigger, or 0 when none is scheduled. */
    var pendingExtremeAt: Long
        get() = prefs.getLong(KEY_PENDING, 0L)
        set(value) = prefs.edit(commit = true) { putLong(KEY_PENDING, value) }

    /**
     * Wall-clock millis when the current extreme session began ringing, or 0 when nothing is ringing.
     * Survives process death and reboot, so a cut-off session can resume and its safety cap keeps counting.
     */
    var ringingSince: Long
        get() = prefs.getLong(KEY_RINGING_SINCE, 0L)
        set(value) = prefs.edit(commit = true) { putLong(KEY_RINGING_SINCE, value) }

    val ringing: Boolean get() = ringingSince != 0L

    /** Alarm volume to put back after a session, or -1. Kept here so a killed process can still restore it. */
    var savedAlarmVolume: Int
        get() = prefs.getInt(KEY_SAVED_VOLUME, -1)
        set(value) = prefs.edit(commit = true) { putInt(KEY_SAVED_VOLUME, value) }

    /** Appends to a short on-device trail of what the alarm path did; shown in the debug panel. */
    fun log(event: String) {
        Log.i(TAG, event)
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        synchronized(LOG_LOCK) {
            val lines = (readLog() + "$stamp  $event").takeLast(MAX_LOG_LINES)
            prefs.edit { putString(KEY_LOG, lines.joinToString("\n")) }
        }
    }

    fun readLog(): List<String> = prefs.getString(KEY_LOG, "").orEmpty().lines().filter { it.isNotBlank() }

    fun clearLog() = prefs.edit { remove(KEY_LOG) }

    private companion object {
        const val TAG = "Daily"
        const val KEY_PENDING = "pending_extreme_at"
        const val KEY_RINGING_SINCE = "ringing_since"
        const val KEY_SAVED_VOLUME = "saved_alarm_volume"
        const val KEY_LOG = "log"
        const val MAX_LOG_LINES = 120
        val LOG_LOCK = Any()
    }
}

/** Storage that is readable before the first unlock after boot. */
fun Context.deviceProtected(): Context =
    if (isDeviceProtectedStorage) this else createDeviceProtectedStorageContext()
