package es.pana

import org.junit.Assert.*
import org.junit.Test

class ActivationCheckTest {
    @Test
    fun receivesOnlyOneInvocationPerAttempt() {
        var now = 1_000L
        val check = ActivationCheck { now }
        assertFalse(check.receive())
        check.start()
        now = 15_999L
        assertTrue(check.receive())
        assertEquals(ActivationCheck.State.Received, check.state.value)
        assertFalse(check.receive())
    }

    @Test
    fun rejectsInvocationAtDeadlineEvenBeforeUiTimeout() {
        var now = 1_000L
        val check = ActivationCheck { now }
        check.start()
        now = 16_000L
        assertFalse(check.receive())
        assertEquals(ActivationCheck.State.Expired, check.state.value)
    }

    @Test
    fun cancelledAttemptCannotExpireOrReceive() {
        var now = 1_000L
        val check = ActivationCheck { now }
        check.start()
        val cancelled = check.state.value as ActivationCheck.State.Waiting
        check.clear()
        now = cancelled.deadline
        check.expire(cancelled)
        assertFalse(check.receive())
        assertEquals(ActivationCheck.State.Idle, check.state.value)
    }

    @Test
    fun lateTimeoutCannotChangeANewerAttempt() {
        var now = 1_000L
        val check = ActivationCheck { now }
        check.start()
        val previous = check.state.value as ActivationCheck.State.Waiting
        check.clear()
        check.start()
        val current = check.state.value as ActivationCheck.State.Waiting
        now = current.deadline
        check.expire(previous)
        assertSame(current, check.state.value)
        check.expire(current)
        assertEquals(ActivationCheck.State.Expired, check.state.value)
    }
}
