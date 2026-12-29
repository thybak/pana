package es.pana

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal enum class ClockReply { UNAVAILABLE, SENT, COMPLETE, ABORTED, UNKNOWN }

// Main-thread confined. Each Android session can claim at most one request for its lifetime.
internal class ClockRequest(
    private val targetPackage: String,
    private val launchDeadline: Long = Long.MAX_VALUE,
    private val now: () -> Long,
) {
    val token = UUID.randomUUID().toString()
    private val deadline = now() + 6_000
    private val result = CompletableDeferred<ClockReply>()
    private var callerJob: Job? = null
    private var release: (() -> Unit)? = null
    private var launched = false
    private var attemptingLaunch = false

    suspend fun run(show: (String) -> Unit): ClockReply {
        try {
            val context = currentCoroutineContext()
            context.ensureActive()
            callerJob = context[Job]
            show(token)
            return withTimeoutOrNull(deadline - now()) { result.await() } ?: fallback()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            return fallback()
        } finally {
            callerJob = null
            result.cancel()
            release?.invoke()
            release = null
        }
    }

    fun claim(id: String, finish: () -> Unit): Boolean {
        if (id != token || callerJob?.isActive != true || !result.isActive || release != null) return false
        release = finish
        return true
    }

    fun launchIfAllowed(allowed: () -> Boolean, launch: () -> Boolean) {
        if (release == null || launched || attemptingLaunch || !result.isActive) return
        try {
            val limit = minOf(deadline, launchDeadline)
            if (now() >= limit || !allowed() || now() >= limit || callerJob?.isActive != true || !result.isActive) {
                end()
                return
            }
            attemptingLaunch = true
            launched = launch()
            attemptingLaunch = false
            if (!launched) end()
        } catch (cancelled: CancellationException) {
            result.cancel(cancelled)
            throw cancelled
        } catch (_: RuntimeException) {
            end()
        }
    }

    fun reply(caller: String?, confirmed: Boolean) {
        if (!launched || caller != targetPackage || !result.isActive) return
        if (now() >= deadline) end()
        else result.complete(if (confirmed) ClockReply.COMPLETE else ClockReply.ABORTED)
    }

    // Task finish is not a reply. Leave the callback window open until the original deadline.
    fun taskFinished() {
        if (now() >= deadline) end()
    }

    private fun fallback() = when {
        launched -> ClockReply.SENT
        attemptingLaunch -> ClockReply.UNKNOWN
        else -> ClockReply.UNAVAILABLE
    }
    fun end() { result.complete(fallback()) }
}
