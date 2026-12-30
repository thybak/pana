package es.pana

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal class ClockCoordinator(
    private val context: Context,
    private val consent: ClockConsent,
    private val sessionEnd: Long,
    private val prepareAudio: suspend () -> Boolean,
    private val ask: suspend (String) -> Boolean,
    private val listen: suspend (Long) -> String?,
) {
    private fun currentConsent() = consent.restrictTo(ListeningOptions.load(context).clockConsent)

    suspend fun schedule(command: Command, review: suspend (Command, String) -> TurnOutcome): TurnOutcome {
        if (!currentConsent().allows(context.blocked())) return reviewConsent(command, review)
        val assistant = Sessions.assistant
        if (assistant == null || !assistant.readyForClock()) {
            return review(command, assistantClockIssue(context) ?: "El asistente de Pana está ocupado. ")
        }
        val target = context.voiceClockTarget(command) ?: return review(command, missingHandler(command))

        val resolved = if (command.alternative != null) {
            val clarification = AlarmClarification(command)
            val answer = clarify(clarification)
            if (answer != null && clarification.isCancellation(answer)) {
                return TurnOutcome("Alarma cancelada.", Cue.ERROR)
            }
            answer?.let(clarification::select) ?: return if (currentConsent().allows(context.blocked())) {
                review(command, "No se pudo aclarar la hora por voz. ")
            } else reviewConsent(command, review)
        } else command

        currentCoroutineContext().ensureActive()
        val allowed = currentConsent()
        if (!allowed.allows(context.blocked())) return reviewConsent(resolved, review)
        if (SystemClock.elapsedRealtime() >= sessionEnd) {
            return review(resolved, "Se agotó el tiempo de escucha. ")
        }
        val reply = assistant.send(resolved, allowed, target, launchDeadline = sessionEnd)
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            Log.d("PanaClock", "Clock request: $reply")
        }
        return when (reply) {
            ClockReply.UNAVAILABLE -> {
                if (!currentConsent().allows(context.blocked())) reviewConsent(resolved, review)
                else {
                    val reason = assistantClockIssue(context) ?: if (context.voiceClockTarget(resolved) != target) {
                        missingHandler(resolved)
                    } else "Android no pudo abrir Reloj por voz. "
                    review(resolved, reason)
                }
            }
            ClockReply.SENT -> TurnOutcome("Solicitud enviada a Reloj.", Cue.SENT)
            ClockReply.COMPLETE -> TurnOutcome(resolved.clockConfirmation(), Cue.SCHEDULED)
            ClockReply.ABORTED -> TurnOutcome("Reloj no completó la solicitud.", Cue.ERROR)
            ClockReply.UNKNOWN -> TurnOutcome("No se pudo comprobar el envío. Revisa Reloj.", Cue.ERROR)
        }
    }

    suspend fun reviewConsent(command: Command, review: suspend (Command, String) -> TurnOutcome): TurnOutcome {
        val reason = if (currentConsent().voice) "El envío con bloqueo está desactivado. "
            else "El envío en segundo plano está desactivado. "
        return review(command, reason)
    }

    private suspend fun clarify(clarification: AlarmClarification): String? =
        withTimeoutOrNull(sessionEnd - SystemClock.elapsedRealtime()) {
            if (!prepareAudio() || !currentConsent().allows(context.blocked()) || !ask(clarification.question)) {
                return@withTimeoutOrNull null
            }
            if (!currentConsent().allows(context.blocked())) return@withTimeoutOrNull null
            val deadline = minOf(sessionEnd, SystemClock.elapsedRealtime() + 8_000L)
            listen(deadline)?.takeIf { SystemClock.elapsedRealtime() < deadline }
        }

    private fun missingHandler(command: Command): String =
        if (command.kind == Command.Kind.ALARM) "No hay Reloj compatible por voz para alarmas. "
        else "No hay Reloj compatible por voz para temporizadores. "

    private fun Command.clockConfirmation() =
        if (kind == Command.Kind.ALARM) "Reloj ha confirmado la alarma de las ${number.clockLabel()}."
        else "Reloj ha confirmado el temporizador."
}

internal fun assistantClockIssue(context: Context): String? = when {
    !context.assistantActive() -> "Pana no es el asistente de Android. "
    Sessions.assistant == null -> "Android no ha conectado con Pana. Vuelve a elegir Pana como asistente. "
    else -> null
}
