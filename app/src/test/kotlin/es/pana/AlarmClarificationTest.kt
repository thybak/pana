package es.pana

import org.junit.Assert.*
import org.junit.Test

class AlarmClarificationTest {
    @Test fun selectsOnlyAnExplicitOfferedTime() {
        val alarm = AlarmClarification(Command.parse("avísame a las siete y media"))
        for ((answer, minutes) in mapOf(
            "La primera" to 450,
            "la segunda" to 1170,
            "De la mañana" to 450,
            "de la tarde" to 1170,
            "a las diecinueve treinta" to 1170,
        )) {
            assertEquals(Command(Command.Kind.ALARM, number = minutes), alarm.select(answer))
        }
        for (answer in listOf("sí", "a las siete y media", "a las diecinueve", "no", "cancela", "no, la segunda")) {
            assertNull(alarm.select(answer))
        }
    }

    @Test fun distinguishesExplicitCancellationFromAnUnresolvedAnswer() {
        val alarm = AlarmClarification(Command.parse("alarma a las siete"))
        for (answer in listOf("No.", "cancela")) assertTrue(alarm.isCancellation(answer))
        for (answer in listOf("sí", "no, la segunda", "la primera")) assertFalse(alarm.isCancellation(answer))
    }

    @Test fun ordinalChoicesFollowTheSameOrderAsTheSpokenQuestionAcrossMidnight() {
        val alarm = AlarmClarification(Command.parse("alarma a las doce menos cuarto"))
        assertEquals(listOf(705, 1425), alarm.choices)
        assertTrue(alarm.question.indexOf("11 y 45") in 0 until alarm.question.indexOf("23 y 45"))
        assertEquals(705, alarm.select("la primera")?.number)
        assertEquals(1425, alarm.select("a las doce menos cuarto de la noche")?.number)
    }
}
