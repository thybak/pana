package es.pana

import java.time.LocalTime

internal object SpanishTimeParser {
    private val clock = Regex(
        "(?:a|para|para a) las? (.+?)(?: (de la manana|de la madrugada|de la tarde|de la noche|del mediodia))?"
    )
    private val digital = Regex("([0-9]{1,2}):([0-9]{2})")
    private val spoken = Regex("([a-z]+|[0-9]{1,2})(?:( y | menos | )(.+))?")

    // Input is normalized by Command.clean. Resolve the reference hour before
    // subtraction so that "las doce menos cuarto de la noche" wraps to 23:45.
    fun parse(text: String): Command {
        when (text) {
            "al mediodia", "a mediodia", "para el mediodia", "para mediodia" -> return alarm(LocalTime.NOON)
            "a medianoche", "a la medianoche", "para medianoche", "para la medianoche" -> return alarm(LocalTime.MIDNIGHT)
        }
        val (time, period) = clock.matchEntire(text)?.destructured ?: return Command.INVALID
        val numeric = digital.matchEntire(time)
        val hour: Int
        val offset: Int
        if (numeric != null) {
            hour = numeric.groupValues[1].toInt()
            offset = numeric.groupValues[2].toInt()
            if (offset > 59) return Command.INVALID
        } else {
            val (hours, separator, minutes) = spoken.matchEntire(time)?.destructured ?: return Command.INVALID
            hour = Command.parseNumber(hours)
            val amount = when {
                minutes.isEmpty() -> 0
                minutes == "cuarto" && separator != " " -> 15
                minutes == "media" && separator == " y " -> 30
                minutes.length > 2 && minutes.all { it.isDigit() } -> return Command.INVALID
                else -> Command.parseNumber(minutes)
            }
            if (amount !in 0..59 || (separator == " menos " && amount == 0)) return Command.INVALID
            offset = if (separator == " menos ") -amount else amount
        }
        if (hour !in 0..23 || (period.isNotEmpty() && hour !in 1..12)) return Command.INVALID
        val resolved = when (period) {
            "" -> hour
            "de la manana" -> hour % 12
            "de la madrugada" -> if (hour % 12 <= 6) hour % 12 else return Command.INVALID
            "de la tarde" -> hour % 12 + 12
            "de la noche" -> when (hour) {
                12 -> 0
                in 6..11 -> hour + 12
                else -> return Command.INVALID
            }
            "del mediodia" -> if (hour == 12) 12 else return Command.INVALID
            else -> return Command.INVALID
        }
        val result = LocalTime.of(resolved, 0).plusMinutes(offset.toLong())
        return alarm(result, numeric == null && period.isEmpty() && hour in 1..12)
    }

    private fun alarm(time: LocalTime, ambiguous: Boolean = false) = Command(
        Command.Kind.ALARM,
        number = time.toSecondOfDay() / 60,
        alternative = if (ambiguous) time.plusHours(12).toSecondOfDay() / 60 else null,
    )
}
