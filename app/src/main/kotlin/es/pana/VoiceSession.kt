package es.pana

// A null result keeps the microphone open. Only a final phrase can arm the next turn.
internal class VoiceSession(wake: Boolean, var deadline: Long, private val end: Long = Long.MAX_VALUE) {
    var waiting = wake
        private set

    fun accept(text: String, keyword: String, now: Long): Command? {
        if (now >= deadline) return if (waiting) null else Command.INVALID
        if (!waiting) return if (text.isBlank()) null else Command.parse(text)
        val direct = Command.parse(text, wake = true)
        if (direct != Command.INVALID) return direct
        val phrase = Command.clean(text)
        if (phrase.startsWith("hola pana ")) return Command.INVALID
        if (phrase != "hola pana") {
            if (keyword != "hola pana") return null
            // Free dictation can omit "pana". Reject conflicting words like "hola para".
            if (phrase.startsWith("hola ")) {
                return Command.parse(text.substringAfter(' ')).takeUnless { it == Command.INVALID }
            }
            if (phrase !in listOf("hola", "ola", "")) return null
        }
        waiting = false
        deadline = minOf(end, now + 12_000L)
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

    fun turn(now: Long): VoiceSession {
        val deadline = if (wake) end else now + 12_000L
        return VoiceSession(wake, deadline, deadline)
    }

    fun anotherTurn(now: Long) = wake && repeat && now < end
}
