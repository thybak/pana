package es.pana

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class ClockReading(val wall: Long, val elapsed: Long, val boot: Int, val zone: ZoneId)

internal data class ClockDeadline(val wall: Long, val elapsed: Long?, val boot: Int) {
    // After reboot the elapsed clock has a new origin. Recover the remaining
    // duration from the last wall estimate, then use elapsed time again.
    fun restore(now: ClockReading): ClockDeadline = when {
        elapsed == null -> this
        boot != now.boot -> ClockDeadline(wall, now.elapsed + (wall - now.wall), now.boot)
        else -> copy(wall = now.wall + (elapsed - now.elapsed))
    }

    fun label(zone: ZoneId): String {
        val time = Instant.ofEpochMilli(wall).atZone(zone)
        return if (elapsed == null) "Alarma a las ${time.format(DateTimeFormatter.ofPattern("HH:mm"))}"
        else "Temporizador hasta las ${time.format(DateTimeFormatter.ofPattern("HH:mm:ss"))}"
    }

    companion object {
        fun create(command: Command, now: ClockReading): ClockDeadline? {
            if (command.alternative != null) return null
            val value = command.number
            return when {
                command.kind == Command.Kind.TIMER && value in 1..86400 ->
                    ClockDeadline(now.wall + value * 1000L, now.elapsed + value * 1000L, now.boot)
                command.kind == Command.Kind.ALARM && value in 0..1439 -> {
                    val local = Instant.ofEpochMilli(now.wall).atZone(now.zone)
                    val target = local.toLocalDate().atStartOfDay().plusMinutes(value.toLong())
                    // Consider both occurrences of a repeated hour. Refuse a
                    // missing hour instead of silently shifting it to tomorrow.
                    if (target > local.toLocalDateTime() && now.zone.rules.getValidOffsets(target).isEmpty()) {
                        return null
                    }
                    val next = (0L..1L).firstNotNullOfOrNull { days ->
                        val candidate = target.plusDays(days)
                        now.zone.rules.getValidOffsets(candidate).map { candidate.toInstant(it).toEpochMilli() }
                            .firstOrNull { it > now.wall }
                    } ?: return null
                    ClockDeadline(next, null, now.boot)
                }
                else -> null
            }
        }
    }
}
