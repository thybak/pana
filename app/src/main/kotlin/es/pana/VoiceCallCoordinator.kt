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
        if (now() >= sessionEnd || !audioReady()) return cancelled()
        currentCoroutineContext().ensureActive()
        if (!ask("¿Llamo a ${contact.name}? Para confirmar, di sí, llama. Para cancelar, di cancela.")) return cancelled()
        val confirmation = CallConfirmation(now(), sessionEnd)
        if (!allowed() || !audioReady() || now() >= confirmation.deadline) return cancelled()
        if (!confirmation.accept(listen(confirmation.deadline), now())) return cancelled()
        if (resolve(command)?.singleOrNull() != contact || !availableFor(contact.number)) return cancelled()
        currentCoroutineContext().ensureActive()
        if (!audioReady()) return cancelled()
        releaseRoute()
        // The last checks and Telecom invocation run without suspension on the main dispatcher.
        currentCoroutineContext().ensureActive()
        if (!allowed() || now() >= confirmation.deadline) return cancelled()
        return if (request(contact.number)) {
            TurnOutcome("Solicitud de llamada enviada a Teléfono.", endSession = true)
        } else {
            TurnOutcome("No se pudo enviar la solicitud de llamada.", endSession = true)
        }
    }

    private fun cancelled() = TurnOutcome("Llamada cancelada.", Cue.ERROR)
}
