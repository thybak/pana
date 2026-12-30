package es.pana

import java.util.concurrent.atomic.AtomicReference

// Only the currently waiting capture publishes this one-shot signal.
internal class WakeActivation(private val deadline: Long) {
    private enum class State { WAITING, REQUESTED, CLOSED }
    private val state = AtomicReference(State.WAITING)

    fun request(now: Long) = now < deadline && state.compareAndSet(State.WAITING, State.REQUESTED)

    fun consume() = state.compareAndSet(State.REQUESTED, State.CLOSED)

    fun close() {
        state.set(State.CLOSED)
    }
}

// Speech activation requires a final phrase.
internal class VoiceSession(wake: Boolean, var deadline: Long, private val end: Long = Long.MAX_VALUE) {
    var waiting = wake
        private set
    var activatedExplicitly = false
        private set

    fun activate(now: Long, explicit: Boolean = false): Boolean {
        if (!waiting || now >= deadline) return false
        waiting = false
        activatedExplicitly = explicit
        deadline = minOf(end, now + 12_000L)
        return true
    }

    fun accept(text: String, wakeMatched: Boolean, now: Long): Command? {
        if (now >= deadline) return if (waiting) null else Command.INVALID
        if (!waiting) return if (text.isBlank()) null else Command.parse(text)
        val wakeText = Command.wakeInput(text)
        val direct = Command.parse(wakeText, wake = true)
        if (direct != Command.INVALID) return direct
        val phrase = Command.clean(wakeText)
        if (phrase.startsWith("hola pana ")) return Command.INVALID
        if (phrase != "hola pana") {
            if (!wakeMatched) return null
            // Free dictation can omit "pana". Reject conflicting words like "hola para".
            if (phrase.startsWith("hola ")) {
                return Command.parse(text.substringAfter(' ')).takeUnless { it == Command.INVALID }
            }
            if (phrase !in listOf("hola", "ola", "")) return null
        }
        activate(now)
        return null
    }
}

// A session owns the budget. A new turn must never reset it.
internal class ListeningSession(
    val wake: Boolean,
    private val repeat: Boolean,
    minutes: Int,
    start: Long,
    private val lowPower: Boolean = false,
) {
    val end = when {
        !wake -> start + 12_000L
        minutes == 0 -> Long.MAX_VALUE
        else -> start + minutes * 60_000L
    }

    val useKeywordDecoder get() = wake && !lowPower

    fun turn() = VoiceSession(wake, end, end)

    fun anotherTurn(now: Long) = wake && repeat && now < end
}
