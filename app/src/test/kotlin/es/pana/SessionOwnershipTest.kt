package es.pana

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class SessionOwnershipTest {
    @Test fun directAndRecognitionCannotInterruptWake() {
        val audio = AudioOwner()
        val wake = audio.acquire(automatic = true, assistant = true)
        assertNull(audio.acquire(assistant = true))
        assertNull(audio.acquire())
        audio.release(wake)
        val manual = checkNotNull(audio.acquire())
        audio.release(wake)
        assertSame(manual, audio.owner)
        assertFalse(manual.assistant)
        audio.release(manual)
        assertNull(audio.owner)
        assertNull(AudioOwner().owner)
    }

    @Test fun oldPauseDoesNotClearReplacement() {
        val foreground = Foreground<Any>()
        val first = Any()
        val second = Any()
        foreground.resume(first)
        foreground.resume(second)
        foreground.pause(first)
        assertSame(second, foreground.current)
        foreground.pause(second)
        assertNull(foreground.current)
    }

    @Test fun reviewReleasesAfterCueBeforeWaitingEnds() = runBlocking {
        val events = mutableListOf<String>()
        val tap = CompletableDeferred<Unit>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            withReviewPrompt({ events.add("cue") }, { events.add("release") }) { tap.await() }
        }
        assertTrue(job.isActive)
        assertEquals(listOf("cue", "release"), events)
        tap.complete(Unit)
        job.join()
    }

    @Test fun cancelledReviewReleasesDuringCue() = runBlocking {
        var releases = 0
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            withReviewPrompt({ awaitCancellation() }, { releases++ }) { awaitCancellation() }
        }
        job.cancelAndJoin()
        assertEquals(1, releases)
    }

    @Test fun legacyConsentIsPreservedOnlyForExclusiveVoiceClock() {
        for (locked in listOf(false, true)) {
            val retained = storedClockConsent(native = false, voice = true, locked = locked)
            assertEquals(ClockConsent(voice = true, locked = locked), retained)
            for ((native, voice) in listOf(false to false, true to false, true to true)) {
                assertEquals(ClockConsent(), storedClockConsent(native, voice, locked))
            }
            assertEquals(retained, storedClockConsent(native = false, voice = retained.voice, locked = retained.locked))
        }
    }

    @Test fun disablingVoiceClockAlsoRevokesLockConsent() {
        val enabled = ListeningOptions(voiceClock = true, lockedClock = true)
        val disabled = enabled.withVoiceClock(false)
        assertEquals(ClockConsent(), disabled.clockConsent)
        assertFalse(disabled.lockedClock)
        assertEquals(ClockConsent(voice = true), disabled.withVoiceClock(true).clockConsent)
        assertEquals(ClockConsent(), ListeningOptions().clockConsent)
    }
}
