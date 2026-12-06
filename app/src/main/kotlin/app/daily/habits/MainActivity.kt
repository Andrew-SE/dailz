package app.daily.habits

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import app.daily.habits.debug.SpikePanel
import app.daily.habits.extreme.ExtremeActivity
import app.daily.habits.extreme.ExtremeSession
import app.daily.habits.scheduling.AlarmScheduler

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A force-stop wipes alarms without telling the app, so they are rebuilt on every launch.
        if (savedInstanceState == null) AlarmScheduler.rescheduleFromStore(this, reason = "app opened")
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    SpikePanel()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Opening the app is not a way around the task.
        if (ExtremeSession.state.value.active) startActivity(ExtremeActivity.intent(this))
    }
}
