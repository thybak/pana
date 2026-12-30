package es.pana

import org.junit.Assert.*
import org.junit.Test

class ListeningTest {
    @Test fun missingOrUnknownMicrophoneSettingsKeepTheirLegacyDefaults() {
        assertEquals(MicrophonePolicy.PHONE, storedMicrophone(null, MicrophonePolicy.PHONE))
        assertEquals(MicrophonePolicy.BLUETOOTH, storedMicrophone(null, MicrophonePolicy.BLUETOOTH))
        assertEquals(MicrophonePolicy.BLUETOOTH, storedMicrophone("unknown", MicrophonePolicy.BLUETOOTH))
        assertEquals(MicrophonePolicy.HYBRID, storedMicrophone("HYBRID", MicrophonePolicy.BLUETOOTH))
    }

    @Test fun hybridUsesBluetoothForDirectOrdersOnlyWhenAHeadsetIsAvailable() {
        val hybrid = MicrophonePolicy.HYBRID
        assertEquals(MicrophonePolicy.BLUETOOTH, hybrid.forSession(wake = false, headsetAvailable = true))
        assertEquals(MicrophonePolicy.PHONE, hybrid.forSession(wake = false, headsetAvailable = false))
        for (headsetAvailable in listOf(true, false)) {
            assertEquals(hybrid, hybrid.forSession(wake = true, headsetAvailable = headsetAvailable))
        }
        assertTrue(hybrid.needsBluetoothPermission)
    }

    @Test fun explicitMicrophoneChoicesDoNotDependOnHeadsetAvailability() {
        for (wake in listOf(true, false)) {
            assertEquals(MicrophonePolicy.PHONE, MicrophonePolicy.PHONE.forSession(wake, headsetAvailable = true))
            assertEquals(MicrophonePolicy.BLUETOOTH, MicrophonePolicy.BLUETOOTH.forSession(wake, headsetAvailable = false))
        }
    }

    @Test fun automaticStartKeepsItsOwnMicrophonePreference() {
        val options = ListeningOptions(microphone = MicrophonePolicy.HYBRID, headsetMicrophone = MicrophonePolicy.PHONE)
        assertEquals(MicrophonePolicy.PHONE, options.forStart(automatic = true).microphone)
        assertEquals(MicrophonePolicy.HYBRID, options.forStart(automatic = false).microphone)
    }

    @Test fun onlyAnAddressedUnknownCommandEndsTheTurn() {
        val turn = VoiceSession(true, 60_000)
        assertNull(VoiceSession(true, 100).accept("ruido", false, 100))
        assertNull(turn.accept("apaga la luz", false, 1))
        assertNull(turn.accept("hola para", true, 2))
        assertEquals(Command.INVALID, turn.accept("¡Hola Pana apaga la luz!", false, 3))
        assertNull(turn.accept("hola pana", false, 4))
        assertEquals(Command.INVALID, turn.accept("apaga la luz", false, 5))
        assertEquals(Command.INVALID, VoiceSession(false, 60_000).accept("apaga la luz", false, 1))
    }

    @Test fun directNeverRepeats() {
        val session = ListeningSession(false, true, 0, 100)
        assertEquals(12100L, session.end)
        assertEquals(session.end, session.turn().deadline)
        assertFalse(session.anotherTurn(101))
    }

    @Test fun playbackFocusStartsBeforeDirectCaptureOrAfterTheGreeting() {
        assertEquals(PlaybackFocusTiming.BEFORE_CAPTURE, PlaybackFocusTiming.forSession(wake = false, pausePlayback = true))
        assertEquals(PlaybackFocusTiming.ON_GREETING, PlaybackFocusTiming.forSession(wake = true, pausePlayback = true))
        assertEquals(PlaybackFocusTiming.DISABLED, PlaybackFocusTiming.forSession(wake = false, pausePlayback = false))
        assertEquals(PlaybackFocusTiming.DISABLED, PlaybackFocusTiming.forSession(wake = true, pausePlayback = false))
    }

    @Test fun wakeBudgetIncludesLastCommand() {
        val session = ListeningSession(true, true, 2, 0)
        val turn = VoiceSession(true, session.end, session.end)
        turn.accept("hola pana", false, 119999)
        assertEquals(120000L, turn.deadline)
        assertEquals(Command.INVALID, turn.accept("abre música", false, session.end))
        assertTrue(session.anotherTurn(119999))
        assertFalse(session.anotherTurn(session.end))
    }

    @Test fun explicitActivationAcceptsAnOrderWithoutAGreeting() {
        val session = ListeningSession(true, true, 2, 0)
        val turn = session.turn()
        val request = WakeActivation(turn.deadline)
        assertNull(turn.accept("abre música", false, 99))
        assertTrue(request.request(100))
        assertFalse(request.request(101))
        assertTrue(request.consume())
        assertTrue(turn.activate(100, explicit = true))
        assertTrue(turn.activatedExplicitly)
        assertFalse(request.consume())
        assertFalse(turn.activate(200, explicit = true))
        assertEquals(12100L, turn.deadline)
        assertEquals(Command.parse("abre música"), turn.accept("abre música", false, 200))
        assertTrue(session.anotherTurn(200))
        val next = session.turn()
        assertTrue(next.waiting)
        assertEquals(120000L, next.deadline)
        assertFalse(request.request(201))
    }

    @Test fun explicitActivationCannotExtendOrReviveACompletedSession() {
        val session = ListeningSession(true, false, 2, 0)
        val turn = session.turn()
        assertTrue(turn.activate(119999, explicit = true))
        assertEquals(120000L, turn.deadline)
        assertEquals(Command.INVALID, turn.accept("abre música", false, 120000))
        assertFalse(session.anotherTurn(119999))
        assertFalse(session.turn().activate(120000, explicit = true))
        assertFalse(WakeActivation(session.end).request(120000))
        assertFalse(ListeningSession(false, false, 0, 0).turn().activate(1, explicit = true))
    }

    @Test fun closingTheWakeWindowDropsAnUnconsumedRequest() {
        val turn = ListeningSession(true, true, 2, 0).turn()
        val request = WakeActivation(turn.deadline)
        assertTrue(request.request(100))
        assertNull(turn.accept("hola pana", false, 101))
        request.close()
        assertFalse(request.consume())
        assertFalse(request.request(102))
        assertFalse(turn.activate(102, explicit = true))
        assertFalse(turn.activatedExplicitly)
        assertEquals(12101L, turn.deadline)
    }

    @Test fun unlimitedRequiresExplicitRepeatAndFreshGreeting() {
        assertFalse(ListeningSession(true, false, 0, 0).anotherTurn(1))
        val session = ListeningSession(true, true, 0, 0)
        assertTrue(session.anotherTurn(86400000))
        val first = VoiceSession(true, session.end)
        first.accept("hola pana", false, 1)
        assertEquals(Command.INVALID, first.accept("", false, 12001))
        assertNull(VoiceSession(true, session.end).accept("abre música", false, 12002))
    }
}
