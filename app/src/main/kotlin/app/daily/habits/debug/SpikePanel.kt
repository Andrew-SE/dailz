package app.daily.habits.debug

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import app.daily.habits.R
import app.daily.habits.data.DeviceStore
import app.daily.habits.extreme.VoiceLines
import app.daily.habits.scheduling.AlarmScheduler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Developer panel for proving the extreme-mode chain on a real phone before the app is built on top of
 * it. Not part of the product UI, so its texts are not translated.
 */
@Composable
fun SpikePanel() {
    val context = LocalContext.current
    val store = remember { DeviceStore(context) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            tick++
        }
    }
    val status = remember(tick) { SpikeStatus.read(context) }
    val log = remember(tick) { store.readLog().asReversed() }
    var voice by remember { mutableStateOf(if (VoiceLines.file(context).isFile) "připravena" else "zatím není") }

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) context.open(appNotificationSettings(context))
        tick++
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Daily – zkouška extreme módu", style = MaterialTheme.typography.titleLarge)
        Text(status.device, style = MaterialTheme.typography.bodySmall)

        Heading("Oprávnění")
        StatusRow("Notifikace", status.notifications) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.open(appNotificationSettings(context))
            }
        }
        StatusRow("Přesné budíky", status.exactAlarms) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri(context)))
            }
        }
        StatusRow("Celá obrazovka při zamčení", status.fullScreen) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                context.open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri(context)))
            }
        }
        StatusRow("Zobrazení přes jiné aplikace (volitelné)", status.overlay) {
            context.open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri(context)))
        }
        StatusRow("Bez omezení baterie (doporučené)", status.batteryUnrestricted) {
            context.open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        Heading("Řvaná hláška")
        Text("Stav: $voice")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, locale) in listOf("Připravit česky" to Locale.forLanguageTag("cs-CZ"), "Anglicky" to Locale.US)) {
                OutlinedButton(onClick = {
                    voice = "připravuji…"
                    VoiceLines.render(context, localizedSample(context, locale), locale) { error ->
                        voice = if (error == null) "připravena (${locale.language})" else "chyba: $error"
                        store.log("voice: ${error ?: "rendered for ${locale.toLanguageTag()}"}")
                    }
                }) { Text(label) }
            }
        }

        Heading("Spuštění")
        Text(
            when {
                status.ringing -> "Právě zvoní."
                status.pendingAt > 0 -> "Naplánováno na ${clock(status.pendingAt)}."
                else -> "Nic naplánováno."
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, seconds) in listOf("Za 10 s" to 10, "Za 1 min" to 60, "Za 5 min" to 300)) {
                Button(onClick = {
                    AlarmScheduler.scheduleExtreme(context, System.currentTimeMillis() + seconds * 1_000L)
                    tick++
                }) { Text(label) }
            }
        }
        // Long delays are for leaving the phone untouched, to catch a vendor's battery saver killing the alarm.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, hours) in listOf("Za 1 h" to 1, "Za 8 h" to 8)) {
                Button(onClick = {
                    AlarmScheduler.scheduleExtreme(context, System.currentTimeMillis() + hours * 3_600_000L)
                    tick++
                }) { Text(label) }
            }
            OutlinedButton(onClick = {
                AlarmScheduler.cancelExtreme(context)
                tick++
            }) { Text("Zrušit") }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Heading("Záznam (nejnovější nahoře)", Modifier.weight(1f))
            TextButton(onClick = {
                store.clearLog()
                tick++
            }) { Text("Smazat") }
        }
        for (line in log) {
            Text(line, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun StatusRow(label: String, granted: Boolean, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("${if (granted) "✓" else "✗"}  $label", Modifier.weight(1f))
        if (!granted) TextButton(onClick = onFix) { Text("Povolit") }
    }
}

private data class SpikeStatus(
    val device: String,
    val notifications: Boolean,
    val exactAlarms: Boolean,
    val fullScreen: Boolean,
    val overlay: Boolean,
    val batteryUnrestricted: Boolean,
    val pendingAt: Long,
    val ringing: Boolean,
) {
    companion object {
        fun read(context: Context): SpikeStatus {
            val store = DeviceStore(context)
            val fullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
            return SpikeStatus(
                device = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
                exactAlarms = AlarmScheduler.canScheduleExact(context),
                fullScreen = fullScreen,
                overlay = Settings.canDrawOverlays(context),
                batteryUnrestricted = context.getSystemService(PowerManager::class.java)
                    .isIgnoringBatteryOptimizations(context.packageName),
                pendingAt = store.pendingExtremeAt,
                ringing = store.ringing,
            )
        }
    }
}

private fun clock(millis: Long): String = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(millis))

private fun packageUri(context: Context): Uri = Uri.fromParts("package", context.packageName, null)

private fun appNotificationSettings(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        DeviceStore(this).log("panel: settings screen not available: ${intent.action}")
    }
}

/** The sample line in [locale], whatever language the app itself is showing. */
private fun localizedSample(context: Context, locale: Locale): String {
    val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
    return context.createConfigurationContext(configuration).getString(R.string.extreme_voice_sample)
}
