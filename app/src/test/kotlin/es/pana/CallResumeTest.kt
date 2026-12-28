package es.pana

import es.pana.CallResume.State.*
import org.junit.Assert.assertEquals
import org.junit.Test

class CallResumeTest {
    @Test fun idleAloneDoesNotProveTheAttemptEnded() {
        val resume = CallResume(100, Long.MAX_VALUE)
        assertEquals(STARTING, resume.observe(100, sawOffHook = false, busy = false, audioReady = true))
        assertEquals(STARTING, resume.observe(10_000, sawOffHook = false, busy = true, audioReady = false))
        assertEquals(STOP, resume.observe(15_100, sawOffHook = false, busy = false, audioReady = true))
    }

    @Test fun hangingUpWhileDialingCanResumeWithoutAConversation() {
        val resume = CallResume(100, 25_000)
        assertEquals(IN_CALL, resume.observe(500, sawOffHook = true, busy = true, audioReady = false))
        assertEquals(RECOVERING, resume.observe(1_000, sawOffHook = true, busy = false, audioReady = true))
        assertEquals(READY, resume.observe(1_300, sawOffHook = true, busy = false, audioReady = true))
    }

    @Test fun aQuickAttemptCanFinishBeforeTheFirstTelecomSample() {
        val resume = CallResume(100, 25_000)
        assertEquals(RECOVERING, resume.observe(500, sawOffHook = true, busy = false, audioReady = true))
        assertEquals(READY, resume.observe(800, sawOffHook = true, busy = false, audioReady = true))
    }

    @Test fun waitsUntilAllCallsAndTheAudioHandoffAreOver() {
        val resume = CallResume(100, Long.MAX_VALUE)
        assertEquals(IN_CALL, resume.observe(30_000, sawOffHook = true, busy = true, audioReady = false))
        assertEquals(RECOVERING, resume.observe(31_000, sawOffHook = true, busy = false, audioReady = true))
        assertEquals(IN_CALL, resume.observe(31_150, sawOffHook = true, busy = true, audioReady = true))
        assertEquals(RECOVERING, resume.observe(33_000, sawOffHook = true, busy = false, audioReady = false))
        assertEquals(RECOVERING, resume.observe(33_500, sawOffHook = true, busy = false, audioReady = true))
        assertEquals(READY, resume.observe(33_800, sawOffHook = true, busy = false, audioReady = true))
    }

    @Test fun originalDeadlineAndAudioRecoveryLimitStillApply() {
        val finite = CallResume(100, 1_000)
        assertEquals(IN_CALL, finite.observe(500, sawOffHook = true, busy = true, audioReady = false))
        assertEquals(STOP, finite.observe(1_000, sawOffHook = true, busy = false, audioReady = true))

        val unlimited = CallResume(100, Long.MAX_VALUE)
        assertEquals(RECOVERING, unlimited.observe(500, sawOffHook = true, busy = false, audioReady = false))
        assertEquals(STOP, unlimited.observe(5_500, sawOffHook = true, busy = false, audioReady = false))
    }
}
