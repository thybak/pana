package es.pana

import org.junit.Assert.*
import org.junit.Test

class ListeningTest {
    @Test fun onlyAnAddressedUnknownCommandEndsTheTurn() {
        val turn = VoiceSession(true, 60_000)
        assertNull(VoiceSession(true, 100).accept("ruido", "", 100))
        assertNull(turn.accept("apaga la luz", "", 1))
        assertNull(turn.accept("hola para", "hola pana", 2))
        assertEquals(Command.INVALID, turn.accept("¡Hola Pana apaga la luz!", "", 3))
        assertNull(turn.accept("hola pana", "", 4))
        assertEquals(Command.INVALID, turn.accept("apaga la luz", "", 5))
        assertEquals(Command.INVALID, VoiceSession(false, 60_000).accept("apaga la luz", "", 1))
    }

    @Test fun directNeverRepeats() {
        val session = ListeningSession(false, true, 0, 100)
        assertEquals(12100L, session.end)
        assertFalse(session.anotherTurn(101))
    }

    @Test fun wakeBudgetIncludesLastCommand() {
        val session = ListeningSession(true, true, 2, 0)
        val turn = VoiceSession(true, session.end, session.end)
        turn.accept("hola pana", "", 119999)
        assertEquals(120000L, turn.deadline)
        assertEquals(Command.INVALID, turn.accept("abre música", "", session.end))
        assertTrue(session.anotherTurn(119999))
        assertFalse(session.anotherTurn(session.end))
    }

    @Test fun unlimitedRequiresExplicitRepeatAndFreshGreeting() {
        assertFalse(ListeningSession(true, false, 0, 0).anotherTurn(1))
        val session = ListeningSession(true, true, 0, 0)
        assertTrue(session.anotherTurn(86400000))
        val first = VoiceSession(true, session.end)
        first.accept("hola pana", "", 1)
        assertEquals(Command.INVALID, first.accept("", "", 12001))
        assertNull(VoiceSession(true, session.end).accept("abre música", "", 12002))
    }
}
