package es.pana

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// All calls are serialized on the main thread. A waiting instance identifies one attempt.
internal class ActivationCheck(private val now: () -> Long) {
    sealed interface State {
        data object Idle : State
        class Waiting(val deadline: Long) : State
        data object Received : State
        data object Expired : State
    }

    private val current = MutableStateFlow<State>(State.Idle)
    val state = current.asStateFlow()

    fun start() {
        current.value = State.Waiting(now() + 15_000)
    }

    fun clear() {
        current.value = State.Idle
    }

    fun expire(attempt: State.Waiting) {
        if (current.value === attempt && now() >= attempt.deadline) {
            current.value = State.Expired
        }
    }

    fun receive(): Boolean {
        val attempt = current.value as? State.Waiting ?: return false
        expire(attempt)
        if (current.value !== attempt) return false
        current.value = State.Received
        return true
    }
}
