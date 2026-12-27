package es.pana

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClockDeadlineTest {
    private fun reading(iso: String) = ClockReading(
        Instant.parse(iso).toEpochMilli(), 5000L, 3, ZoneId.of("Europe/Madrid")
    )

    @Test fun alarmUsesNextOccurrence() {
        val now = reading("2026-10-25T00:45:00Z")
        // Europe/Madrid repeats 02:30 at 01:30 UTC.
        val command = Command(Command.Kind.ALARM, number = 150)
        assertEquals(reading("2026-10-25T01:30:00Z").wall, ClockDeadline.create(command, now)?.wall)
        assertNull(ClockDeadline.create(command, reading("2026-03-29T00:00:00Z")))
        assertNull(ClockDeadline.create(command.copy(alternative = 870), now))
        assertNull(ClockDeadline.create(command.copy(number = 1440), now))
        assertNull(ClockDeadline.create(Command.INVALID, now))
    }

    @Test fun timerIgnoresClockEditsAndRestoresAcrossReboot() {
        val now = reading("2026-01-02T03:04:05Z")
        val timer = checkNotNull(ClockDeadline.create(Command(Command.Kind.TIMER, number = 60), now))
        val moved = now.copy(wall = now.wall + 3_600_000, elapsed = 15_000)
        val adjusted = timer.restore(moved)
        assertEquals(65_000L, adjusted.elapsed)
        assertEquals(moved.wall + 50_000, adjusted.wall)
        val reboot = moved.copy(wall = moved.wall + 20_000, elapsed = 2000, boot = 4)
        assertEquals(32_000L, adjusted.restore(reboot).elapsed)
    }
}
