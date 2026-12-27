package es.pana

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal enum class PlaybackFocusTiming {
    DISABLED, BEFORE_CAPTURE, ON_GREETING;

    companion object {
        fun forSession(wake: Boolean, pausePlayback: Boolean) = when {
            !pausePlayback -> DISABLED
            wake -> ON_GREETING
            else -> BEFORE_CAPTURE
        }
    }
}

// Each interaction owns one request. Android and the player handle playback recovery.
internal class PlaybackFocus(
    private val audio: AudioManager,
    private val onLost: () -> Unit,
) : AutoCloseable {
    private var held: AudioFocusRequest? = null

    // Accessed on the main thread, including callbacks from Android.
    fun request() {
        if (held != null) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setOnAudioFocusChangeListener({ change ->
                if (held != null && change < 0) onLost()
            }, Handler(Looper.getMainLooper()))
            .build()
        if (audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) held = request
    }

    suspend fun awaitCallHandoff() {
        if (held == null) return
        // placeCall() can return before Telecom takes over. A SIM picker or rejected request
        // may never change the audio mode, so don't keep the player paused indefinitely.
        withTimeoutOrNull(1_000) {
            while (audio.mode != AudioManager.MODE_IN_CALL) delay(50)
        }
    }

    override fun close() {
        val request = held ?: return
        held = null
        audio.abandonAudioFocusRequest(request)
    }
}
