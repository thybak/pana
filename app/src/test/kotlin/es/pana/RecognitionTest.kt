package es.pana

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class RecognitionTest {
    @Test fun punctuatedWakeRequiresTheExactGreetingAndPreservesAccents() {
        listOf("Hola para", "Hola Ana", "Hola, Ana. Abre vídeos", "Hola Pana... abre vídeos").forEach { text ->
            val turn = VoiceSession(wake = true, deadline = 12_000)
            assertNull(turn.accept(text, wakeMatched = false, now = 100))
            assertTrue(turn.waiting)
        }
        val turn = VoiceSession(wake = true, deadline = 12_000)
        assertEquals(
            Command(kind = Command.Kind.WEATHER, value = "málaga"),
            turn.accept("Hola, Pana. ¿Qué tiempo hace en Málaga?", wakeMatched = false, now = 100),
        )
    }

    @Test fun punctuatedConfirmationStillRequiresAnExactCompletedAnswer() {
        assertTrue(CallConfirmation(0, 8_000).accept("Sí.", 300))
        assertTrue(CallConfirmation(0, 8_000).accept("Sí, llama.", 300))
        assertTrue(CallConfirmation(0, 8_000).accept("Confirmo.", 300))
        listOf("¿Sí?", "Sí...", "Sí…", "Sí, pero no.", "¿Confirmo?", "Confirmo...", "Confirmo…",
            "Creo que sí.", "No, sí.", "Sí, llama, pero no.")
            .forEach { assertFalse(CallConfirmation(0, 8_000).accept(it, 300)) }
        assertFalse(CallConfirmation(0, 8_000).accept("Confirmo.", 8_000))
    }

    @Test fun replayKeepsSampleOrderAndUsesOnlyTheValidPartOfTheLastChunk() {
        val frames = mutableListOf<List<Short>>()
        val engine = FakeRecognitionEngine({ samples, _ ->
            frames += samples.toList()
            null
        })
        engine.use {
            it.openStream().use { stream ->
                val pcm = byteArrayOf(0, -128, 0, 0, -1, 127)
                stream.replayPcm(ByteArrayInputStream(pcm), chunkSamples = 2) { fail("Unexpected utterance") }
            }
        }
        assertEquals(listOf(listOf(Short.MIN_VALUE, 0.toShort()), listOf(Short.MAX_VALUE)), frames)
    }

    @Test fun replayDoesNotFinalizeAtEndOfFileOrAcceptATruncatedSample() {
        val engine = FakeRecognitionEngine({ _, _ -> null })
        engine.use {
            it.openStream().use { stream ->
                stream.replayPcm(ByteArrayInputStream(byteArrayOf(0, 0))) { fail("Unexpected utterance") }
                assertThrows(IllegalArgumentException::class.java) {
                    stream.replayPcm(ByteArrayInputStream(byteArrayOf(0))) { fail("Unexpected utterance") }
                }
            }
        }
        assertEquals(1, engine.acceptedChunks)
    }

    @Test fun wakeEvidenceAppliesOnlyToTheCurrentFinalUtterance() {
        val turn = VoiceSession(wake = true, deadline = 60_000)
        val engine = FakeRecognitionEngine({ samples, wakeEnabled ->
            when (samples.single().toInt()) {
                1 -> null
                2 -> FinalUtterance("hola para", wakeEnabled)
                3 -> FinalUtterance("hola", wakeEnabled)
                else -> FinalUtterance("tiempo en París", wakeEnabled)
            }
        })
        val finals = mutableListOf<FinalUtterance>()
        val commands = mutableListOf<Command?>()
        engine.use {
            it.openStream(withWakeDetection = true).use { stream ->
                val pcm = byteArrayOf(1, 0, 2, 0, 3, 0, 4, 0)
                stream.replayPcm(ByteArrayInputStream(pcm), chunkSamples = 1, awaitingWake = { turn.waiting }) {
                    finals += it
                    commands += turn.accept(it.text, it.wakeMatched, 100)
                }
            }
        }
        assertEquals(listOf(true, true, false), finals.map { it.wakeMatched })
        assertEquals(listOf(null, null, Command.parse("tiempo en París")), commands)
        assertEquals(12_100L, turn.deadline)
    }

    @Test fun lowPowerWakeCanUseAnExactGreetingWithoutSupportingWakeEvidence() {
        val session = ListeningSession(wake = true, repeat = true, minutes = 1, start = 0, lowPower = true)
        val turn = session.turn()
        val engine = FakeRecognitionEngine({ samples, wakeEnabled ->
            FinalUtterance(if (samples.single() == 1.toShort()) "hola" else "hola pana abre vídeos", wakeEnabled)
        })
        val commands = mutableListOf<Command?>()
        engine.use {
            it.openStream(withWakeDetection = session.useKeywordDecoder).use { stream ->
                val pcm = byteArrayOf(1, 0, 2, 0)
                stream.replayPcm(ByteArrayInputStream(pcm), chunkSamples = 1, awaitingWake = { turn.waiting }) {
                    commands += turn.accept(it.text, it.wakeMatched, 100)
                }
            }
        }
        assertEquals(listOf(null, Command.parse("abre vídeos")), commands)
        assertTrue(session.turn().waiting)
        assertEquals(listOf(false), engine.wakeDetection)
    }

    @Test fun lateFinalAnswersAreDiscardedAndAnAlreadyInvalidStreamIsNotFed() {
        var current = true
        val engine = FakeRecognitionEngine({ _, _ ->
            current = false
            FinalUtterance("confirmo")
        })
        engine.use {
            it.openStream().use { stream ->
                val samples = shortArrayOf(1)
                val result = stream.acceptWhileCurrent(samples, samples.size) { current }
                assertFalse(CallConfirmation(0, 10_000).accept(result.singleOrNull()?.text, 1))
                assertTrue(stream.acceptWhileCurrent(samples, samples.size) { current }.isEmpty())
                assertEquals(1, engine.acceptedChunks)
            }
        }
    }

    @Test fun replacementStreamsStartFreshAndCloseBeforeTheModelEvenOnFailure() {
        val engine = FakeRecognitionEngine(
            { _, _ -> null }, // Audio buffered before explicit activation.
            { _, _ -> FinalUtterance("llama a mamá") },
            { _, _ -> FinalUtterance("cancela") },
            { _, _ -> error("decoder failed") },
        )
        val error = assertThrows(IllegalStateException::class.java) {
            engine.use {
                val samples = shortArrayOf(1)
                it.openStream(withWakeDetection = true).use { stream ->
                    assertTrue(stream.acceptWhileCurrent(samples, samples.size, awaitingWake = true) { true }.isEmpty())
                }
                it.openStream().use { stream ->
                    assertEquals("llama a mamá", stream.acceptWhileCurrent(samples, samples.size) { true }.single().text)
                }
                it.openStream().use { stream ->
                    val answer = stream.acceptWhileCurrent(samples, samples.size) { true }
                    assertFalse(CallConfirmation(0, 10_000).accept(answer.singleOrNull()?.text, 1))
                }
                it.openStream().use { stream -> stream.acceptWhileCurrent(samples, samples.size) { true } }
            }
        }
        assertEquals("decoder failed", error.message)
        assertEquals(listOf(true, false, false, false), engine.wakeDetection)
        assertEquals(4, engine.closedStreams)
        assertTrue(engine.closed)
    }
}

private class FakeRecognitionEngine(
    vararg scripts: (ShortArray, Boolean) -> FinalUtterance?,
) : RecognitionEngine {
    private val scripts = scripts.iterator()
    val wakeDetection = mutableListOf<Boolean>()
    var acceptedChunks = 0
        private set
    var closedStreams = 0
        private set
    var closed = false
        private set

    override fun openStream(withWakeDetection: Boolean): RecognitionStream {
        check(!closed && closedStreams == wakeDetection.size)
        val script = scripts.next()
        wakeDetection += withWakeDetection
        return object : RecognitionStream {
            private var streamClosed = false

            override fun accept(samples: ShortArray, count: Int, awaitingWake: Boolean): List<FinalUtterance> {
                check(!streamClosed)
                acceptedChunks++
                return listOfNotNull(script(samples.copyOf(count), withWakeDetection && awaitingWake))
            }

            override fun close() {
                check(!streamClosed)
                streamClosed = true
                closedStreams++
            }
        }
    }

    override fun close() {
        check(!closed && closedStreams == wakeDetection.size)
        closed = true
    }
}
