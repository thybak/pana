package es.pana

import es.pana.Command.Kind

internal enum class Route { REJECT, WEATHER, VISIBLE, NATIVE_CLOCK, VOICE_CLOCK, REVIEW, VOICE_CALL }

internal data class CallConsent(val enabled: Boolean = false, val locked: Boolean = false) {
    fun restrictTo(current: CallConsent): CallConsent {
        val allowed = enabled && current.enabled
        return CallConsent(allowed, allowed && locked && current.locked)
    }

    fun allows(locked: Boolean, permission: Boolean) = enabled && permission && (!locked || this.locked)
}

internal data class ClockConsent(
    val native: Boolean = false,
    val voice: Boolean = false,
    val locked: Boolean = false,
) {
    // A settings change may revoke consent during a session, never expand it.
    fun restrictTo(current: ClockConsent) =
        if (native != current.native || voice != current.voice) ClockConsent()
        else copy(locked = locked && current.locked)
}

internal val Command.isClock get() = kind == Kind.ALARM || kind == Kind.TIMER

internal fun Command.route(
    locked: Boolean,
    visible: Boolean,
    allowWeather: Boolean,
    clock: ClockConsent = ClockConsent(),
    assistantReady: Boolean = false,
    handlerAvailable: Boolean = false,
    calls: CallConsent = CallConsent(),
    canCall: Boolean = false,
): Route = when {
    kind == Kind.INVALID -> Route.REJECT
    kind == Kind.ALARM && (number !in 0..1439 || (alternative != null && alternative !in 0..1439)) -> Route.REJECT
    kind == Kind.TIMER && (number !in 1..86400 || alternative != null) -> Route.REJECT
    kind == Kind.WEATHER -> if ((visible && !locked) || allowWeather) Route.WEATHER else Route.REJECT
    visible && !locked -> Route.VISIBLE
    kind == Kind.CALL && channel == "telefono" && calls.allows(locked, canCall) -> Route.VOICE_CALL
    !isClock || alternative != null || clock.native == clock.voice -> Route.REVIEW
    locked && !clock.locked -> Route.REVIEW
    clock.native -> Route.NATIVE_CLOCK
    assistantReady && handlerAvailable -> Route.VOICE_CLOCK
    else -> Route.REVIEW
}

// Only immediately executable commands may reach the activity without another user gesture.
internal fun Command.permitted(locked: Boolean, visible: Boolean, allowWeather: Boolean) =
    route(locked, visible, allowWeather) in listOf(Route.VISIBLE, Route.WEATHER)

// Notification text must never include a contact or transcript.
internal fun Command.reviewAction(): String = when (kind) {
    Kind.ALARM -> if (alternative != null) "elegir la hora" else "enviar la alarma de las ${number.clockLabel()} a Reloj"
    Kind.TIMER -> "enviar el temporizador de $number s a Reloj"
    Kind.APP -> if (value == "com.metrolist.music") "abrir MetroList" else "abrir NewPipe"
    Kind.CALL -> if (channel == "telefono") "abrir el marcador" else "revisar el chat"
    else -> "volver a Pana"
}

internal fun Int.clockLabel() = java.time.LocalTime.of(this / 60, this % 60).toString()

internal fun Command.reviewPrompt(locked: Boolean): String {
    val action = when (kind) {
        Kind.ALARM -> if (alternative != null) "elegir la hora" else "enviar la alarma a Reloj"
        Kind.TIMER -> "enviar el temporizador a Reloj"
        Kind.CALL -> "confirmar el contacto"
        else -> "continuar"
    }
    val step = if (locked) "Desbloquea el móvil y toca" else "Toca"
    return "$step la notificación para $action."
}
