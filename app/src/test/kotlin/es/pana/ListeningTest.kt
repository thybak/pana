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
