package es.pana

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class VoiceCallCoordinator(
    private val resolve: suspend (Command) -> List<PhoneMatch>?,
    private val allowed: () -> Boolean,
    private val availableFor: (String) -> Boolean,
    private val audioReady: () -> Boolean,
    private val ask: suspend (String) -> Boolean,
    private val listen: suspend (Long) -> String?,
    private val releaseRoute: () -> Unit,
    private val request: (String) -> Boolean,
    private val now: () -> Long,
    private val sessionEnd: Long,
    private val reportCancellation: (String) -> Unit = {},
    private val prepareAudio: suspend () -> Boolean = { true },
    private val beforeRequest: () -> Unit = {},
) {
    // Before the question, unresolved prerequisites can use the manual dialer flow.
    // Afterwards a failed confirmation always cancels this attempt.
    suspend fun call(command: Command, review: suspend (String) -> TurnOutcome): TurnOutcome {
        if (!allowed()) return review("")
        val matches = resolve(command) ?: return review("No se pudo consultar la agenda. ")
        if (matches.isEmpty()) return TurnOutcome("No hay teléfonos para ese nombre.", Cue.ERROR)
        val contact = matches.singleOrNull() ?: return review("He encontrado varios números. ")
        if (!availableFor(contact.number)) return review("Ese destino requiere revisión manual. ")
        if (!allowed()) return review("")
        if (now() >= sessionEnd || !prepareAudio() || !audioReady()) return cancelled("question_unavailable")
        currentCoroutineContext().ensureActive()
        if (!allowed()) return cancelled("authorization_changed")
        if (now() >= sessionEnd) return cancelled("question_unavailable")
        if (!ask("¿Llamo a ${contact.name}? Di confirmo o cancela.")) {
            return cancelled("question_incomplete")
        }
        val confirmation = CallConfirmation(now(), sessionEnd)
        if (!allowed()) return cancelled("authorization_changed")
        if (!audioReady()) return cancelled("audio_route_lost")
        if (now() >= confirmation.deadline) return cancelled("confirmation_expired")
        val answer = listen(confirmation.deadline)
        val answeredAt = now()
        if (answeredAt >= confirmation.deadline) return cancelled("confirmation_expired")
        if (answer == null) return cancelled("no_final_answer")
        if (!confirmation.accept(answer, answeredAt)) return cancelled("answer_not_affirmative")
        if (resolve(command)?.singleOrNull() != contact || !availableFor(contact.number)) {
            return cancelled("destination_recheck_failed")
        }
        currentCoroutineContext().ensureActive()
        if (!audioReady()) return cancelled("audio_route_lost")
        releaseRoute()
        beforeRequest()
        // The last checks and Telecom invocation run without suspension on the main dispatcher.
        currentCoroutineContext().ensureActive()
        if (!allowed()) return cancelled("authorization_changed")
        if (now() >= confirmation.deadline) return cancelled("confirmation_expired")
        return if (request(contact.number)) {
            TurnOutcome("Solicitud de llamada enviada a Teléfono.", endSession = true, callSubmitted = true)
        } else {
            TurnOutcome("No se pudo enviar la solicitud de llamada.", endSession = true)
        }
    }

    private fun cancelled(reason: String): TurnOutcome {
        reportCancellation(reason)
        return TurnOutcome("Llamada cancelada.", Cue.ERROR)
    }
}
