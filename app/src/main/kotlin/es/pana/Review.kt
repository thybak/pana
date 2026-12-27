package es.pana

import android.os.SystemClock
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred

// Main-thread only. The exported launcher never accepts command content from an intent.
internal class Review(val command: Command) {
    val action = "es.pana.REVIEW." + UUID.randomUUID()
    val expires = SystemClock.elapsedRealtime() + 60_000
    val opened = CompletableDeferred<Main>()

    companion object {
        var current: Review? = null

        fun accept(action: String?, activity: Main) {
            val request = current ?: return
            if (request.action == action && SystemClock.elapsedRealtime() < request.expires &&
                Sessions.foreground.current === activity && !activity.blocked()
            ) request.opened.complete(activity)
        }
    }
}
