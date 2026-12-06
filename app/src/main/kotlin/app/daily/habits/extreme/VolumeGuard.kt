package app.daily.habits.extreme

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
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
        if (audio.isVolumeFixed) return false
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        if (headphonesConnected()) {
            // Full alarm volume straight into someone's ears can damage hearing: cap it and never raise it.
            val cap = max / 2
            if (current > cap) setVolume(cap)
            return false
        }
        return current < max && setVolume(max)
    }

    private fun headphonesConnected(): Boolean =
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in IN_EAR_OUTPUTS }

    fun restore() {
        val saved = store.savedAlarmVolume
        if (saved < 0) return
        setVolume(saved)
        // Android 17 silently ignores volume changes made from the background. Keep the saved level until
        // the change is seen to have taken effect, so a later attempt can still put it back.
        if (audio.isVolumeFixed || audio.getStreamVolume(AudioManager.STREAM_ALARM) == saved) store.savedAlarmVolume = -1
    }

    private fun setVolume(level: Int): Boolean = try {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, level, 0)
        true
    } catch (e: SecurityException) {
        store.log("volume: change refused: ${e.message}")
        false
    }

    private companion object {
        /** Outputs that sit in or on the ear. Bluetooth speakers also report as A2DP; capping those is the safe side. */
        val IN_EAR_OUTPUTS = buildSet {
            add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
            add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
            add(AudioDeviceInfo.TYPE_USB_HEADSET)
            add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) add(AudioDeviceInfo.TYPE_HEARING_AID)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
    }
}
