package app.daily.habits.extreme

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daily.habits.R
import app.daily.habits.data.DeviceStore

/** The task screen. It shows over the lock screen and cannot be backed out of; only a right answer ends it. */
class ExtremeActivity : ComponentActivity() {
    private var input by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        DeviceStore(this).log("screen: shown (phone locked: $locked)")

        // Back must not be a way out. Predictive back on Android 16 only honours a registered callback.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })

        setContent {
            val state by ExtremeSession.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.active) {
                if (!state.active) finish()
            }
            MaterialTheme(colorScheme = darkColorScheme()) {
                ExtremeScreen(
                    state = state,
                    input = input,
                    onDigit = ::typeDigit,
                    onDelete = ::deleteDigit,
                    onSubmit = ::submit,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ExtremeSession.setScreenVisible(true)
    }

    override fun onStop() {
        ExtremeSession.setScreenVisible(false)
        super.onStop()
    }

    /**
     * Lets a physical keyboard (and test tooling) answer, and stops the volume keys from being a mute
     * button. Handled before the view tree sees the keys: otherwise Enter would press whichever keypad
     * button happens to hold focus.
     */
    // androidx marks its own dispatchKeyEvent as library-internal, which lint also applies to this
    // ordinary Activity override and its super call.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val handled = when (val code = event.keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> onPress(event) { typeDigit(code - KeyEvent.KEYCODE_0) }
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 ->
                onPress(event) { typeDigit(code - KeyEvent.KEYCODE_NUMPAD_0) }
            KeyEvent.KEYCODE_DEL -> onPress(event) { deleteDigit() }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> onPress(event) { submit() }
            KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> true
            else -> false
        }
        return handled || super.dispatchKeyEvent(event)
    }

    /** Acts on the key going down and swallows the matching key-up as well. */
    private inline fun onPress(event: KeyEvent, action: () -> Unit): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) action()
        return true
    }

    private fun typeDigit(digit: Int) {
        if (input.length < MAX_DIGITS) input += digit
    }

    private fun deleteDigit() {
        input = input.dropLast(1)
    }

    private fun submit() {
        val answer = input.toIntOrNull() ?: return
        input = ""
        ExtremeSession.submit(answer)
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
    }

    companion object {
        private const val MAX_DIGITS = 6

        fun intent(context: Context): Intent = Intent(context, ExtremeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}

private val AlarmRed = Color(0xFF7A0C0C)
private val KEYPAD_ROWS = listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))

@Composable
private fun ExtremeScreen(
    state: ExtremeSession.State,
    input: String,
    onDigit: (Int) -> Unit,
    onDelete: () -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AlarmRed)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.extreme_title), color = Color.White, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.weight(1f))
        Text(
            text = state.problem?.text.orEmpty(),
            color = Color.White,
            fontSize = 52.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = input.ifEmpty { "?" },
            color = Color.White,
            fontSize = 44.sp,
            fontWeight = FontWeight.Medium,
        )
        val note = when {
            state.pausedForCall -> stringResource(R.string.extreme_paused_for_call)
            state.mistakes > 0 -> pluralStringResource(R.plurals.extreme_mistakes, state.mistakes, state.mistakes)
            else -> ""
        }
        Text(note, color = Color.White, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.height(28.dp))
        Spacer(Modifier.weight(1f))
        for (row in KEYPAD_ROWS) {
            KeypadRow {
                for (digit in row) KeypadKey(digit.toString()) { onDigit(digit) }
            }
        }
        KeypadRow {
            KeypadKey("⌫", onClick = onDelete)
            KeypadKey("0") { onDigit(0) }
            KeypadKey(stringResource(R.string.extreme_submit), onClick = onSubmit)
        }
    }
}

@Composable
private fun KeypadRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.KeypadKey(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .weight(1f)
            .height(68.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = AlarmRed),
    ) {
        Text(label, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}
