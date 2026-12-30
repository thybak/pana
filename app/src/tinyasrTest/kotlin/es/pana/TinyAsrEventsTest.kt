package es.pana

import org.junit.Assert.*
import org.junit.Test

class TinyAsrEventsTest {
    @Test fun assemblesTheWholeTurnAcrossChunksEvenWhenTheHeadPredictsAnEarlyEnd() {
        val events = TinyAsrEvents()
        val finals = mutableListOf<FinalUtterance>()
        events.accept("""[{"type":"commit","words":[{"text":"Hola,"},{"text":"Pana."}]},
            {"type":"eou","p":0.53},{"type":"partial","open":[{"text":"pon"}]}]""", finals::add)
        events.accept("""[{"type":"eou","p":0.2},{"type":"commit","words":[{"text":"Pon"},
            {"text":"una"},{"text":"alarma"},{"text":"a"},{"text":"las"}]}]""", finals::add)
        assertTrue(finals.isEmpty())
        events.accept("""[{"type":"commit","words":[{"text":"08"},{"text":":30.","join":true}]},
            {"type":"turn_boundary","complete":true}]""", finals::add)
        val result = finals.single()
        assertEquals("Hola, Pana. Pon una alarma a las 08:30.", result.text)
        assertFalse(result.wakeMatched)
        val command = VoiceSession(wake = true, deadline = 12_000).accept(result.text, result.wakeMatched, 500)
        assertEquals(Command.parse("Pon una alarma a las 08:30"), command)
        assertEquals(Command.Kind.ALARM, command?.kind)
        assertEquals(510, command?.number)
    }

    @Test fun fallbackAndReplacementStreamsDiscardPendingText() {
        val finals = mutableListOf<FinalUtterance>()
        val events = TinyAsrEvents()
        val partialAnswer = """[{"type":"commit","words":[{"text":"Sí."}]}]"""
        events.accept(partialAnswer, finals::add)
        events.accept("""[{"type":"turn_boundary","complete":false},
            {"type":"turn_boundary","complete":true}]""", finals::add)
        events.accept(partialAnswer, finals::add)
        // A new stream gets a new assembler. No finish or shared pending text.
        TinyAsrEvents().accept("""[{"type":"commit","words":[{"text":"No."}]},
            {"type":"turn_boundary","complete":true}]""", finals::add)
        assertEquals(listOf(FinalUtterance("No.")), finals)
        assertFalse(CallConfirmation(0, 8000).accept(finals.single().text, 200))
    }

    @Test fun acceptsASingleWordConfirmationOnlyAfterACompleteBoundary() {
        val finals = mutableListOf<FinalUtterance>()
        val events = TinyAsrEvents()
        events.accept("""[{"type":"commit","words":[{"text":"Sí."}]}]""", finals::add)
        assertTrue(finals.isEmpty())
        events.accept("""[{"type":"turn_boundary","complete":true}]""", finals::add)
        assertTrue(CallConfirmation(0, 8000).accept(finals.single().text, 300))
    }

    @Test fun allowsOnlyAnExactShortReplyWithModelEvidenceInTheBinaryStream() {
        fun reply(text: String, score: String, binaryReply: Boolean = true): List<FinalUtterance> = buildList {
            val events = TinyAsrEvents(binaryReply)
            events.accept("""[{"type":"commit","words":[{"text":"$text"}]},{"type":"eou","p":0.44}]""", ::add)
            assertTrue(isEmpty())
            events.accept("""[{"type":"turn_boundary","complete":false$score}]""", ::add)
        }

        val evidence = ""","short_reply_score":0.31"""
        val yes = reply("Sí.", evidence).single()
        val no = reply("No.", evidence).single()
        assertTrue(CallConfirmation(0, 8000).accept(yes.text, 3500))
        assertFalse(CallConfirmation(0, 8000).accept(no.text, 3500))
        assertTrue(reply("Sí.", evidence, binaryReply = false).isEmpty())
        assertTrue(reply("Sí.", "").isEmpty())
        assertTrue(reply("Sí.", ""","short_reply_score":0.24""").isEmpty())
        for (text in listOf("Sí, pero no.", "¿Sí?", "Sí…", "Sí, sí.", "No, sí.")) {
            assertTrue(reply(text, evidence).isEmpty())
        }
    }

    @Test fun doesNotUseALaterYesAfterDiscardingAnEarlierResponse() {
        val finals = mutableListOf<FinalUtterance>()
        val events = TinyAsrEvents(binaryReply = true)
        events.accept("""[{"type":"commit","words":[{"text":"No."}]},
            {"type":"turn_boundary","complete":false}]""", finals::add)
        events.accept("""[{"type":"commit","words":[{"text":"Sí."}]},
            {"type":"turn_boundary","complete":true}]""", finals::add)
        assertTrue(finals.isEmpty())
    }

    @Test fun emitsMultipleCompleteTurnsInOrderWithoutMixingTheirWords() {
        val finals = mutableListOf<FinalUtterance>()
        TinyAsrEvents().accept("""[{"type":"commit","words":[{"text":"Hola."}]},
            {"type":"turn_boundary","complete":true},{"type":"commit","words":[{"text":"Málaga."}]},
            {"type":"turn_boundary","complete":true}]""", finals::add)
        assertEquals(listOf(FinalUtterance("Hola."), FinalUtterance("Málaga.")), finals)
    }

    @Test fun numericOutputDoesNotTurnAMisrecognizedSentenceIntoAnOrder() {
        // Observed with the pinned native model on synthesized Spanish speech.
        val text = "Con un tiempo y amor de 15 min."
        val turn = VoiceSession(wake = false, deadline = 12_000)
        assertEquals(Command.INVALID, turn.accept(text, wakeMatched = false, now = 500))
        assertEquals(Command(Command.Kind.TIMER, number = 900), Command.parse("Pon un temporizador de 15 minutos."))
    }
}
