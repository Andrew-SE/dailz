package app.daily.habits.extreme

import android.content.Context
import android.media.AudioManager
import app.daily.habits.data.DeviceStore

/** Holds the alarm volume at maximum while ringing and puts the user's own level back afterwards. */
class VolumeGuard(context: Context, private val store: DeviceStore) {
    private val audio = context.getSystemService(AudioManager::class.java)

    fun begin() {
        // Keep an earlier saved level: after a crash mid-session the current volume is our maximum, not the user's.
        if (store.savedAlarmVolume < 0) store.savedAlarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        enforce()
    }

    /** Call repeatedly while ringing. Returns true when the volume had been lowered and was pushed back. */
    fun enforce(): Boolean {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        if (audio.isVolumeFixed || audio.getStreamVolume(AudioManager.STREAM_ALARM) >= max) return false
        return setVolume(max)
    }

    fun restore() {
        val saved = store.savedAlarmVolume
        if (saved < 0) return
        setVolume(saved)
        store.savedAlarmVolume = -1
    }

    private fun setVolume(level: Int): Boolean = try {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, level, 0)
        true
    } catch (e: SecurityException) {
        store.log("volume: change refused: ${e.message}")
        false
    }
}
