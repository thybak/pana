package es.pana

// Each instance belongs to one spoken question. The first final answer consumes it.
internal class CallConfirmation(start: Long, sessionEnd: Long) {
    val deadline = minOf(start + 8_000L, sessionEnd)
    private var answered = false

    fun accept(text: String?, now: Long): Boolean {
        if (answered) return false
        answered = true
        val answer = text?.trim() ?: return false
        if (now >= deadline || '?' in answer || '¿' in answer || answer.endsWith("..") || answer.endsWith('…')) {
            return false
        }
        return Command.clean(answer.replace(',', ' ')) in setOf("si", "si llama", "confirmo", "si llamar")
    }
}

internal fun ordinaryPhoneNumber(number: String) = number.matches(Regex("\\+?[0-9]{7,15}"))
