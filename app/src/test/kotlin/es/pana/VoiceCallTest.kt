package es.pana

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class VoiceCallTest {
    @Test fun confirmationRequiresAnExactTimelyAnswerAndIsConsumedOnce() {
        for (text in listOf("Sí", "si", "Sí, llama", "Confirmo", "Sí llamar")) {
            val confirmation = CallConfirmation(1_000, Long.MAX_VALUE)
            assertEquals(9_000L, confirmation.deadline)
            assertTrue(confirmation.accept(text, 8_999))
            assertFalse(confirmation.accept(text, 8_999))
        }
        for (text in listOf(null, "no", "cancela", "no llames", "no, sí llama", "llama a otra persona")) {
            val confirmation = CallConfirmation(1_000, 3_000)
            assertEquals(3_000L, confirmation.deadline)
            assertFalse(confirmation.accept(text, 2_999))
            assertFalse(confirmation.accept("sí llama", 2_999))
        }
        assertFalse(CallConfirmation(1_000, 3_000).accept("sí", 3_000))
    }

    @Test fun specialNumbersAreNotEligibleForDirectCalls() {
        for (number in listOf("", "112", "+112", "911", "123456", "*123#", "612345678,3", "612345678;3")) {
            assertFalse(ordinaryPhoneNumber(number))
        }
        assertTrue(ordinaryPhoneNumber("612345678"))
        assertTrue(ordinaryPhoneNumber("+34612345678"))
    }

    private val command = Command.parse("llama a ana")
    private val ana = PhoneMatch("Ana", "+34612345678")
    private val other = PhoneMatch("Ana", "+34611111111")

    private class Turn {
        val events = mutableListOf<String>()
        var consent = true
        var route = true
        var now = 100L
        var reads = 0
    }

    private suspend fun Turn.call(
        initial: List<PhoneMatch>?,
        confirmed: List<PhoneMatch>? = initial,
        speak: Boolean = true,
        sent: Boolean = true,
        prepare: Turn.() -> Boolean = { true },
        reply: Turn.() -> String? = { "sí" },
        beforeRequest: Turn.() -> Unit = {},
    ): TurnOutcome = VoiceCallCoordinator(
        resolve = { if (reads++ == 0) initial else confirmed },
        allowed = { consent },
        availableFor = { true },
        audioReady = { route },
        ask = {
            assertEquals("¿Llamo a Ana?", it)
            events += "pregunta"
            speak
        },
        listen = {
            events += "escucha"
            reply()
        },
        releaseRoute = { events += "libera" },
        request = {
            events += it
            sent
        },
        now = { now },
        sessionEnd = 10_000,
        prepareAudio = { prepare() },
        beforeRequest = { beforeRequest() },
    ).call(command) {
        events += "revisión"
        TurnOutcome("Revisión")
    }

    @Test fun sendsExactlyOnceAfterConfirmationAndAudioRelease() = runBlocking {
        for (sent in listOf(false, true)) {
            val turn = Turn()
            val result = turn.call(listOf(ana), sent = sent)
            assertEquals(listOf("pregunta", "escucha", "libera", ana.number), turn.events)
            assertTrue(result.endSession)
            assertEquals(sent, result.callSubmitted)
            assertEquals(2, turn.reads)
        }
    }

    @Test fun preparesTheHeadsetOnlyForAnEligibleCallAndRechecksConsentBeforeSpeaking() = runBlocking {
        val ready = Turn().apply { route = false }
        val result = ready.call(listOf(ana), prepare = {
            events += "conecta"
            route = true
            true
        })
        assertTrue(result.callSubmitted)
        assertEquals(listOf("conecta", "pregunta", "escucha", "libera", ana.number), ready.events)

        val ambiguous = Turn()
        ambiguous.call(listOf(ana, other), prepare = { error("Se abrió el micrófono antes de resolver el destino") })
        assertEquals(listOf("revisión"), ambiguous.events)

        for (prepare in listOf<Turn.() -> Boolean>(
            { false }, { consent = false; true }, { now = 10_000; true },
        )) {
            val turn = Turn()
            assertFalse(turn.call(listOf(ana), prepare = prepare).callSubmitted)
            assertTrue(turn.events.isEmpty())
        }
    }

    @Test fun observesBeforeSubmissionOnlyAfterConfirmationAndChecksTheDeadlineAgain() = runBlocking {
        val turn = Turn()
        val result = turn.call(listOf(ana), beforeRequest = { events += "observa" })
        assertTrue(result.callSubmitted)
        assertEquals(listOf("pregunta", "escucha", "libera", "observa", ana.number), turn.events)

        val expired = Turn()
        val late = expired.call(listOf(ana), beforeRequest = { now = 8_100 })
        assertFalse(late.callSubmitted)
        assertTrue(ana.number !in expired.events)

        for (answer in listOf("no", "cancela")) {
            val cancelled = Turn()
            val declined = cancelled.call(listOf(ana), reply = { answer }, beforeRequest = { events += "observa" })
            assertFalse(declined.endSession)
            assertFalse(declined.callSubmitted)
            assertEquals(listOf("pregunta", "escucha"), cancelled.events)
        }
    }

    @Test fun fallsBackBeforeAskingWhenAgendaIsMissingOrAmbiguous() = runBlocking {
        for (matches in listOf(null, listOf(ana, other))) {
            val turn = Turn()
            turn.call(matches)
            assertEquals(listOf("revisión"), turn.events)
        }
        val turn = Turn()
        turn.call(emptyList())
        assertTrue(turn.events.isEmpty())
    }

    @Test fun cancelsIfSpeechFailsOrTheAnswerOrDestinationIsNoLongerValid() = runBlocking {
        val speechFailure = Turn()
        speechFailure.call(listOf(ana), speak = false)
        assertEquals(listOf("pregunta"), speechFailure.events)
        for (reply in listOf<Turn.() -> String?>(
            { "no" }, { null }, { consent = false; "sí llama" },
            { route = false; "sí llama" }, { now = 8_100; "sí llama" },
        )) {
            val turn = Turn()
            assertFalse(turn.call(listOf(ana), reply = reply).endSession)
            assertTrue(ana.number !in turn.events)
            assertTrue("revisión" !in turn.events)
        }
        val changed = Turn()
        changed.call(listOf(ana), confirmed = listOf(other))
        assertEquals(listOf("pregunta", "escucha"), changed.events)
    }
}
