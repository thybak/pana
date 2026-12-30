package es.pana

internal class AlarmClarification(private val command: Command) {
    val choices = listOf(command.number, checkNotNull(command.alternative)).sorted()
    val question = "¿Pongo la alarma a las ${choices[0].spokenTime()} o a las ${choices[1].spokenTime()}? " +
        "Di la primera, la segunda o no."

    fun isCancellation(answer: String): Boolean = Command.clean(answer) in setOf("no", "cancela")

    fun select(answer: String): Command? {
        val text = Command.clean(answer)
        val time = when (text) {
            "primera", "la primera" -> choices[0]
            "segunda", "la segunda" -> choices[1]
            "de la manana" -> choices.singleOrNull { it < 12 * 60 }
            "de la tarde" -> choices.singleOrNull { it >= 12 * 60 }
            else -> SpanishTimeParser.parse(text).takeIf {
                it.kind == Command.Kind.ALARM && it.alternative == null && it.number in choices
            }?.number
        } ?: return null
        return command.copy(number = time, alternative = null)
    }

    private fun Int.spokenTime(): String {
        val hour = this / 60
        val minutes = this % 60
        return if (minutes == 0) "$hour en punto" else "$hour y $minutes minutos"
    }
}
