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

    @Test fun drainModeNeverTransfersInternalConsentToExternalClock() {
        assertEquals(ClockProvider.REVIEW, storedProvider(true, false, acceptInternal = false))
        assertEquals(ClockProvider.REVIEW, storedProvider(true, true, acceptInternal = false))
        assertEquals(ClockProvider.EXTERNAL, storedProvider(false, true, acceptInternal = false))
    }

    @Test fun legacyProvidersAndLockConsent() {
        for (native in listOf(false, true)) for (voice in listOf(false, true)) {
            val provider = storedProvider(native, voice, acceptInternal = true)
            val options = ListeningOptions(provider = provider, lockedClock = true)
            assertEquals(native && !voice, options.clockConsent.native)
            assertEquals(voice && !native, options.clockConsent.voice)
            assertEquals(native != voice, options.clockConsent.locked)
            for (next in ClockProvider.entries) {
                assertEquals(next == provider && native != voice, options.select(next).clockConsent.locked)
            }
        }
    }
}
