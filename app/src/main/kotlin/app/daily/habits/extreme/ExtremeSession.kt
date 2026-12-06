package app.daily.habits.extreme

import app.daily.core.tasks.MathProblem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * State of the ringing session, shared between the service (which owns the noise) and the task screen
 * (which is only a view). Leaving the screen changes nothing here, so the noise carries on.
 */
object ExtremeSession {
    data class State(
        val active: Boolean = false,
        val problem: MathProblem? = null,
        val mistakes: Int = 0,
        val pausedForCall: Boolean = false,
        /** Whether the task screen is currently on display; the service brings it back when it is not. */
        val screenVisible: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Why the most recent session ended; the service records it. */
    var endReason: String = ""
        private set

    fun begin(problem: MathProblem) {
        _state.value = State(active = true, problem = problem)
    }

    /** Returns true when the answer is right, which ends the session. */
    fun submit(answer: Int): Boolean {
        val current = _state.value
        val problem = current.problem
        if (!current.active || problem == null) return false
        if (answer == problem.answer) {
            end("task solved")
            return true
        }
        _state.update { it.copy(mistakes = it.mistakes + 1) }
        return false
    }

    fun setPausedForCall(paused: Boolean) = _state.update { it.copy(pausedForCall = paused) }

    fun setScreenVisible(visible: Boolean) = _state.update { it.copy(screenVisible = visible) }

    fun end(reason: String) {
        if (_state.value.active) endReason = reason
        _state.value = State()
    }
}
