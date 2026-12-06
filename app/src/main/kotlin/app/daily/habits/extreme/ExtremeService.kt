package app.daily.habits.extreme

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.daily.core.audio.SirenPattern
import app.daily.core.extreme.SessionRules
import app.daily.core.tasks.Difficulty
import app.daily.core.tasks.MathTaskGenerator
import app.daily.habits.BuildConfig
import app.daily.habits.R
import app.daily.habits.data.DeviceStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Owns an extreme session from the alarm firing until the task is solved: the noise, the alarm volume,
 * the wake lock and the notification that leads to the task screen. The screen is only a view of
 * [ExtremeSession]; closing it does not stop anything here.
 */
class ExtremeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var store: DeviceStore
    private lateinit var audioManager: AudioManager

    private var audio: AudioEngine? = null
    private var volume: VolumeGuard? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var session: Job? = null
    private var ringing = false
    private var pausedForCall = false
    private var notificationId = NOTIFICATION_ID

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = DeviceStore(this)
        audioManager = getSystemService(AudioManager::class.java)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always first: it is owed after startForegroundService(), and it re-posts a swiped-away notification.
        promoteToForeground()
        when {
            ringing -> Unit
            intent?.action == ACTION_START -> startRinging("alarm")
            SessionRules.isStillOwed(store.ringingSince, System.currentTimeMillis()) ->
                startRinging("restarted after the process was killed")
            else -> leaveForeground()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (ringing) store.log("service: destroyed while ringing")
        releaseResources()
        scope.cancel()
        super.onDestroy()
    }

    private fun startRinging(reason: String) {
        ringing = true
        // A restart continues the same session, so the safety cap keeps counting from the original start.
        val now = System.currentTimeMillis()
        if (!SessionRules.isStillOwed(store.ringingSince, now)) store.ringingSince = now
        store.pendingExtremeAt = 0
        store.log("service: ringing ($reason)")

        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "daily:extreme")
            .apply { acquire(SessionRules.SAFETY_CAP_MS + WAKE_LOCK_MARGIN_MS) }

        val problem = MathTaskGenerator().next(Difficulty.EASY)
        if (BuildConfig.DEBUG) Log.d(TAG, "problem: ${problem.text} = ${problem.answer}")
        ExtremeSession.begin(problem)

        volume = VolumeGuard(this, store).also { it.begin() }
        audio = AudioEngine(this, store::log).also { it.start(SirenPattern.WAIL, VoiceLines.file(this)) }
        vibrate(true)
        openTaskScreen()

        session = scope.launch {
            launch { watchWhileRinging() }
            ExtremeSession.state.first { !it.active }
            stopRinging(ExtremeSession.endReason)
        }
    }

    /** Polls the few things that have no reliable callback on every Android version we support. */
    private suspend fun watchWhileRinging() {
        val ringingSince = store.ringingSince
        var hiddenSince = SystemClock.elapsedRealtime()
        while (scope.isActive && ringing) {
            val now = SystemClock.elapsedRealtime()
            val inCall = audioManager.mode != AudioManager.MODE_NORMAL
            if (inCall != pausedForCall) setPausedForCall(inCall)
            if (!pausedForCall && volume?.enforce() == true) store.log("volume: lowered by user, pushed back to max")
            // Never during a call: the task screen must not get in the way of answering or hanging up.
            if (pausedForCall || ExtremeSession.state.value.screenVisible) {
                hiddenSince = now
            } else if (now - hiddenSince >= RAISE_AFTER_HIDDEN_MS) {
                hiddenSince = now
                raiseTaskScreen()
            }
            if (SessionRules.capReached(ringingSince, System.currentTimeMillis())) {
                stopRinging("safety cap reached")
                return
            }
            delay(WATCH_INTERVAL_MS)
        }
    }

    private fun setPausedForCall(paused: Boolean) {
        pausedForCall = paused
        ExtremeSession.setPausedForCall(paused)
        if (paused) {
            store.log("service: phone call (audio mode ${audioManager.mode}), pausing")
            audio?.pause()
            vibrate(false)
        } else {
            store.log("service: call over, resuming")
            audio?.resume()
            vibrate(true)
        }
    }

    private fun stopRinging(reason: String) {
        // Ending the session wakes the coroutine that waits for it, which calls back in here: once is enough.
        if (!ringing) return
        store.log("service: stopped ($reason)")
        val finished = session
        session = null
        releaseResources()
        ExtremeSession.end(reason)
        finished?.cancel()
        leaveForeground()
    }

    private fun leaveForeground() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseResources() {
        ringing = false
        pausedForCall = false
        store.ringingSince = 0
        audio?.release()
        audio = null
        vibrate(false)
        volume?.restore()
        volume = null
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private fun promoteToForeground() {
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(notificationId, notification)
        }
    }

    /**
     * The task screen was left (Home, power button, another app). Opening it directly works when Android
     * permits it; a notification under a fresh id makes the system honour the full-screen intent again,
     * which an update of the existing notification would not.
     */
    private fun raiseTaskScreen() {
        store.log("service: task screen hidden, bringing it back")
        try {
            startActivity(ExtremeActivity.intent(this))
        } catch (e: RuntimeException) {
            store.log("service: direct start failed: ${e.javaClass.simpleName}")
        }
        notificationId = if (notificationId == NOTIFICATION_ID) NOTIFICATION_ID_ALTERNATE else NOTIFICATION_ID
        promoteToForeground()
    }

    private fun createChannel() {
        // Silent channel: the service makes the noise itself, at alarm volume, for as long as it takes.
        val channel = NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName(getString(R.string.channel_extreme_name))
            .setDescription(getString(R.string.channel_extreme_description))
            .setSound(null, null)
            .setVibrationEnabled(false)
            .build()
        NotificationManagerCompat.from(this).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openTask = PendingIntent.getActivity(
            this,
            REQUEST_OPEN_TASK,
            ExtremeActivity.intent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Since Android 14 the user can swipe this away; the swipe brings it straight back.
        val repost = PendingIntent.getForegroundService(
            this,
            REQUEST_REPOST,
            Intent(this, ExtremeService::class.java).setAction(ACTION_REPOST),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(getString(R.string.extreme_notification_title))
            .setContentText(getString(R.string.extreme_notification_text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(openTask)
            .setFullScreenIntent(openTask, true)
            .setDeleteIntent(repost)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    /**
     * The full-screen intent only takes over a locked phone. Opening the screen directly also covers the
     * phone being in use, but Android allows that only while the app is visible or the user has granted
     * "display over other apps"; otherwise the system quietly ignores the request.
     */
    private fun openTaskScreen() {
        store.log("service: opening task screen directly (overlay permission: ${Settings.canDrawOverlays(this)})")
        try {
            startActivity(ExtremeActivity.intent(this))
        } catch (e: RuntimeException) {
            store.log("service: direct start failed: ${e.javaClass.simpleName}")
        }
    }

    private fun vibrate(on: Boolean) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        if (!on) return vibrator.cancel()
        val effect = VibrationEffect.createWaveform(VIBRATION_PATTERN, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    companion object {
        private const val TAG = "Daily"
        private const val ACTION_START = "app.daily.habits.extreme.START"
        private const val ACTION_REPOST = "app.daily.habits.extreme.REPOST"
        private const val CHANNEL_ID = "extreme"
        private const val NOTIFICATION_ID = 1
        private const val NOTIFICATION_ID_ALTERNATE = 2
        private const val RAISE_AFTER_HIDDEN_MS = 5_000L
        private const val REQUEST_OPEN_TASK = 2001
        private const val REQUEST_REPOST = 2002
        private const val WATCH_INTERVAL_MS = 300L
        private const val WAKE_LOCK_MARGIN_MS = 60_000L
        private val VIBRATION_PATTERN = longArrayOf(0, 700, 300)

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ExtremeService::class.java).setAction(ACTION_START),
            )
        }
    }
}
