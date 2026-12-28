package es.pana

import android.os.SystemClock
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher

// Lifecycle callbacks and ownership changes are serialized on the main thread.
internal class Foreground<T : Any> {
    private var reference: WeakReference<T>? = null
    val current get() = reference?.get()
    fun resume(activity: T) { reference = WeakReference(activity) }
    fun pause(activity: T) {
        if (current === activity) reference = null
    }
}

internal class AudioOwner {
    class Lease(val automatic: Boolean, val assistant: Boolean) {
        var wakeActivation: WakeActivation? = null

        fun activateWake() {
            wakeActivation?.request(SystemClock.elapsedRealtime())
        }
    }
    var owner: Lease? = null
        private set

    fun acquire(automatic: Boolean = false, assistant: Boolean = false): Lease? {
        if (owner != null) return null
        return Lease(automatic, assistant).also { owner = it }
    }

    fun release(lease: Lease?) {
        if (owner === lease) owner = null
    }
}

internal object Sessions {
    val foreground = Foreground<Main>()
    var assistant: PanaAssistant? = null
    val audio = AudioOwner()
    val activationCheck = ActivationCheck(SystemClock::elapsedRealtime)
    // Native cleanup of a cancelled capture must finish before the next model can load.
    val dispatcher by lazy { Executors.newSingleThreadExecutor().asCoroutineDispatcher() }
}
