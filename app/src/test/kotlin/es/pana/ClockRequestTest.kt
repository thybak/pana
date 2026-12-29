package es.pana

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ClockRequestTest {
    private var now = 0L
    private var launches = 0
    private var finishes = 0
    private fun request() = ClockRequest("clock") { now }
    private fun ClockRequest.show(id: String, allowed: Boolean = true) {
        if (claim(id) { finishes++ }) launchIfAllowed({ allowed }) {
            launches++
            true
        }
    }

    @Test fun taskFinishDoesNotMaskConfirmation() = runBlocking {
        val request = request()
        val result = request.run {
            request.show("wrong")
            request.show(it)
            request.show(it)
            request.taskFinished()
            request.reply("other", false)
            request.reply("clock", true)
            request.reply("clock", false)
        }
        assertEquals(ClockReply.COMPLETE, result)
        assertEquals(1, launches)
        assertEquals(1, finishes)
    }

    @Test fun lateShowCannotLaunch() = runBlocking {
        val request = request()
        assertEquals(ClockReply.UNAVAILABLE, request.run {
            now = 6000
            request.show(it)
        })
        request.show(request.token)
        assertEquals(0, launches)
        assertEquals(1, finishes)
    }

    @Test fun timeoutAfterLaunchAndLateReplyCannotConfirmNextTurn() = runBlocking {
        val first = request()
        assertEquals(ClockReply.SENT, first.run {
            first.show(it)
            now = 6000
        })
        val next = request()
        assertEquals(ClockReply.ABORTED, next.run {
            next.show(first.token)
            next.show(it)
            first.reply("clock", true)
            next.reply("clock", false)
        })
        assertEquals(2, finishes)
        assertEquals(2, launches)
    }

    @Test fun roleLossAndShutdownRespectLaunchBoundary() = runBlocking {
        val before = request()
        assertEquals(ClockReply.UNAVAILABLE, before.run { before.show(it, false) })
        val after = request()
        assertEquals(ClockReply.SENT, after.run {
            after.show(it)
            after.end()
            after.reply("clock", true)
        })
        assertEquals(1, launches)
        assertEquals(2, finishes)
    }

    @Test fun cancellationReleasesSessionAndPropagates() = runBlocking {
        val request = request()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            request.run { request.show(it) }
            fail("Cancellation swallowed")
        }
        job.cancelAndJoin()
        request.reply("clock", true)
        assertTrue(job.isCancelled)
        assertEquals(1, finishes)
    }

    @Test fun cancelledCallerRejectsQueuedShow() = runBlocking {
        val request = request()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { request.run { } }
        job.cancel()
        request.show(request.token)
        job.join()
        assertEquals(0, launches)
    }

    @Test fun lateCallbackWithoutTimerWakeupIsSentOnly() = runBlocking {
        val request = request()
        val result = async(start = CoroutineStart.UNDISPATCHED) { request.run { request.show(it) } }
        now = 6001
        request.reply("clock", true)
        assertEquals(ClockReply.SENT, result.await())
        assertEquals(1, finishes)
    }

    @Test fun rejectedLaunchCanUseManualReview() = runBlocking {
        val request = request()
        assertEquals(ClockReply.UNAVAILABLE, request.run {
            assertTrue(request.claim(it) { finishes++ })
            request.launchIfAllowed({ true }) { false }
        })
        assertEquals(1, finishes)
    }

    @Test fun unexpectedLaunchFailureCannotUseManualReview() = runBlocking {
        val request = request()
        assertEquals(ClockReply.UNKNOWN, request.run {
            assertTrue(request.claim(it) { finishes++ })
            request.launchIfAllowed({ true }) { throw IllegalStateException() }
        })
        assertEquals(1, finishes)
    }

    @Test fun queuedLaunchCannotOutliveTheListeningSession() = runBlocking {
        val request = ClockRequest("clock", launchDeadline = 900) { now }
        assertEquals(ClockReply.UNAVAILABLE, request.run {
            now = 900
            request.show(it)
        })
        assertEquals(0, launches)
    }
}
