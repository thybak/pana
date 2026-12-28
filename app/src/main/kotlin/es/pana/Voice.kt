package es.pana

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class VoiceState(
    val phase: String = "",
    val deadline: Long = 0,
    val output: String = "",
    val waitingForWake: Boolean = false,
) {
    val active get() = phase.isNotEmpty()
}

internal object Voice {
    private val current = MutableStateFlow(VoiceState())
    val state = current.asStateFlow()
    var output: String
        get() = current.value.output
        set(value) = current.update { it.copy(output = value) }

    fun status(phase: String, deadline: Long = 0, waitingForWake: Boolean = false) {
        current.update { it.copy(phase = phase, deadline = deadline, waitingForWake = waitingForWake) }
    }
}
