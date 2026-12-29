package es.pana

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.*

internal enum class Cue { ERROR, REVIEW, SENT, SCHEDULED }
internal data class TurnOutcome(
    val message: String,
    val cue: Cue? = null,
    val read: Boolean = false,
    val endSession: Boolean = false,
    val callSubmitted: Boolean = false,
)

internal suspend fun <T> withReviewPrompt(
    prompt: suspend () -> Unit,
    release: () -> Unit,
    awaitReview: suspend () -> T,
): T = coroutineScope {
    val playback = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            prompt()
        } finally {
            release()
        }
    }
    try {
        awaitReview()
    } finally {
        playback.cancelAndJoin()
    }
}

internal class CommandDispatcher(
    private val context: Context,
    private val options: ListeningOptions,
    private val present: suspend (TurnOutcome) -> Unit,
    private val status: (String, Long) -> Unit,
    private val releaseRoute: () -> Unit,
    private val phone: PhoneCalls,
    private val calls: VoiceCallCoordinator,
    private val clock: ClockCoordinator,
) {
    private fun callConsent() = options.callConsent.restrictTo(ListeningOptions.load(context).callConsent)

    suspend fun dispatch(command: Command): TurnOutcome {
        status("Procesando la orden…", 0)
        val activity = Sessions.foreground.current
        val locked = context.blocked()
        return when (command.route(locked, activity != null, options.weather, options.clockConsent,
            calls = if (command.kind == Command.Kind.CALL && options.voiceCalls) callConsent() else CallConsent(),
            canCall = command.kind == Command.Kind.CALL && options.voiceCalls && phone.permitted())) {
            Route.REJECT -> TurnOutcome(if (command.kind == Command.Kind.WEATHER) {
                "Activa la lectura del tiempo en segundo plano en Ajustes."
            } else "No he entendido la orden.", Cue.ERROR)
            Route.VISIBLE -> {
                if (!command.isClock || command.alternative != null) releaseRoute()
                checkNotNull(activity).executeTurn(command, options.feedback)
            }
            Route.REVIEW -> if (command.isClock) clock.reviewConsent(command, ::review) else review(command)
            Route.VOICE_CALL -> calls.call(command) { reason -> review(command, reason) }
            Route.VOICE_CLOCK -> clock.schedule(command, ::review)
            Route.WEATHER -> {
                status("Consultando el tiempo…", 0)
                val answer = withContext(Dispatchers.IO) { Weather.forecast(command.value) }
                val background = context.blocked() || Sessions.foreground.current == null
                TurnOutcome(answer, read = if (background) options.weather else options.feedback)
            }
        }
    }

    private suspend fun review(command: Command, reason: String = ""): TurnOutcome {
        val request = Review(command)
        Review.current = request
        val activity = try {
            status(reason + "Toca para ${command.reviewAction()}", request.expires)
            withReviewPrompt({
                present(TurnOutcome(reason + command.reviewPrompt(context.blocked()), Cue.REVIEW))
            }, releaseRoute) {
                withTimeoutOrNull(request.expires - SystemClock.elapsedRealtime()) { request.opened.await() }
            }
        } finally {
            if (Review.current === request) Review.current = null
        }
        if (activity == null || activity !== Sessions.foreground.current || context.blocked()) {
            return TurnOutcome("Orden cancelada sin confirmación.", Cue.ERROR)
        }
        status("Procesando la orden…", 0)
        return activity.executeTurn(command, options.feedback)
    }
}
