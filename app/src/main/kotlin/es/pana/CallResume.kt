package es.pana

// All times use the original session's monotonic clock.
internal class CallResume(private val submittedAt: Long, private val sessionEnd: Long) {
    enum class State { STARTING, IN_CALL, RECOVERING, READY, STOP }

    private var recoveryStarted: Long? = null
    private var quietSince: Long? = null

    fun observe(now: Long, sawOffHook: Boolean, busy: Boolean, audioReady: Boolean): State {
        if (now >= sessionEnd) return State.STOP
        if (!sawOffHook) return if (now - submittedAt < 15_000) State.STARTING else State.STOP
        if (busy) {
            recoveryStarted = null
            quietSince = null
            return State.IN_CALL
        }
        val recovering = recoveryStarted ?: now.also { recoveryStarted = it }
        if (now - recovering >= 5_000) return State.STOP
        if (!audioReady) {
            quietSince = null
            return State.RECOVERING
        }
        val quiet = quietSince ?: now.also { quietSince = it }
        return if (now - quiet >= 300) State.READY else State.RECOVERING
    }
}
