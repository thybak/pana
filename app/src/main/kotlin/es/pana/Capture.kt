package es.pana

import android.annotation.SuppressLint
import android.content.Context
import android.media.*
import android.os.SystemClock
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService

private const val RATE = 16_000
private const val MONO = AudioFormat.CHANNEL_IN_MONO
private const val PCM = AudioFormat.ENCODING_PCM_16BIT

internal fun AudioDeviceInfo?.bluetooth() =
    this?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || this?.type == AudioDeviceInfo.TYPE_BLE_HEADSET

internal class Capture(
    private val context: Context,
    private val cancelled: () -> Boolean,
    private val status: (String, Long, Boolean) -> Unit,
    private val transcript: ((String) -> Unit)? = null,
) : AutoCloseable {
    private val model = Model(StorageService.sync(context, "vosk-model-small-es-0.42", "models"))

    private val audio = checkNotNull(context.getSystemService(AudioManager::class.java))
    private var routing = false
    private var headsetId: Int? = null

    fun hasHeadsetRoute(): Boolean =
        routing && headsetId != null && audio.communicationDevice?.id == headsetId

    fun releaseRoute() {
        if (!routing) return
        routing = false
        headsetId = null
        try {
            audio.clearCommunicationDevice()
        } finally {
            audio.mode = AudioManager.MODE_NORMAL
        }
    }

    override fun close() {
        try {
            releaseRoute()
        } finally {
            model.close()
        }
    }

    fun listen(bt: Boolean, session: ListeningSession): Command? {
        if (cancelled()) return Command.INVALID
        val recognizer = Recognizer(model, RATE.toFloat())
        try {
            // Low-power sessions use the full transcript alone to avoid a second
            // continuous decoder. Require an explicit greeting on every turn.
            val detector = if (session.useKeywordDecoder) Recognizer(model, RATE.toFloat(), """["hola pana", "[unk]"]""") else null
            try {
                return record(recognizer, detector, bt, session)
            } finally {
                detector?.close()
            }
        } finally {
            recognizer.close()
        }
    }

    // Reuse the model and the selected headset, but never reuse the command decoder or mic.
    fun listenForConfirmation(bt: Boolean, deadline: Long): String? {
        fun valid() = !cancelled() && SystemClock.elapsedRealtime() < deadline && (!bt || hasHeadsetRoute())
        if (!valid()) return null
        val recognizer = Recognizer(model, RATE.toFloat())
        try {
            return withMic(bt) { mic ->
                val buffer = ShortArray(1600)
                var routed = !bt
                while (valid()) {
                    val count = mic.read(buffer, 0, buffer.size)
                    if (count <= 0 || !valid()) return@withMic null
                    if (bt && !mic.routedDevice.bluetooth()) {
                        if (routed) return@withMic null
                        continue
                    }
                    routed = true
                    if (recognizer.acceptWaveForm(buffer, count)) {
                        val text = JSONObject(recognizer.result).optString("text")
                        if (text.isNotBlank()) return@withMic text
                    }
                }
                null
            }
        } finally {
            recognizer.close()
        }
    }

    // Main requests RECORD_AUDIO and, for forced routing, BLUETOOTH_CONNECT before start.
    @SuppressLint("MissingPermission")
    private inline fun <T> withMic(bt: Boolean, read: (AudioRecord) -> T): T {
        val source = if (bt) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val mic = AudioRecord(source, RATE, MONO, PCM, maxOf(RATE, AudioRecord.getMinBufferSize(RATE, MONO, PCM)))
        try {
            mic.startRecording()
            return read(mic)
        } finally {
            mic.release()
        }
    }

    private fun record(recognizer: Recognizer, detector: Recognizer?, bt: Boolean, budget: ListeningSession): Command? {
        var keepRoute = false
        try {
            if (cancelled()) return Command.INVALID
            if (bt) {
                // The headset profile can connect before Android publishes the audio route.
                var device = audio.availableCommunicationDevices.firstOrNull { it.bluetooth() }
                var retries = 50
                while (device == null && !cancelled() && retries-- > 0) {
                    Thread.sleep(100)
                    device = audio.availableCommunicationDevices.firstOrNull { it.bluetooth() }
                }
                if (cancelled()) return Command.INVALID
                checkNotNull(device)
                audio.mode = AudioManager.MODE_IN_COMMUNICATION
                routing = true
                check(audio.setCommunicationDevice(device))
                headsetId = device.id
                var attempts = 50
                while (!cancelled() && !audio.communicationDevice.bluetooth() && attempts-- > 0) {
                    Thread.sleep(100)
                }
                check(audio.communicationDevice.bluetooth())
            }
            if (cancelled()) return Command.INVALID
            withMic(bt) { mic ->
                val buffer = ShortArray(1600)
                if (bt) {
                    var attempts = 20
                    while (!cancelled() && !mic.routedDevice.bluetooth() && attempts-- > 0) {
                        check(mic.read(buffer, 0, buffer.size) > 0)
                    }
                    check(mic.routedDevice.bluetooth())
                }
                val route = if (bt) "Bluetooth · " else ""
                val session = budget.turn(SystemClock.elapsedRealtime())
                status(route + if (session.waiting) "Esperando «Hola Pana»" else "Di tu orden", session.deadline, false)
                while (!cancelled() && SystemClock.elapsedRealtime() < session.deadline) {
                    val count = mic.read(buffer, 0, buffer.size)
                    check(count > 0 && (!bt || mic.routedDevice.bluetooth()))
                    val waiting = session.waiting
                    if (waiting) detector?.acceptWaveForm(buffer, count)
                    if (!recognizer.acceptWaveForm(buffer, count)) continue
                    val text = JSONObject(recognizer.result).optString("text")
                    if (transcript != null && text.isNotBlank()) {
                        transcript.invoke(text)
                        return null
                    }
                    // Use the same audio boundary for both decoders.
                    val keyword = if (waiting && detector != null) {
                        JSONObject(detector.finalResult).optString("text")
                    } else ""
                    val command = session.accept(text, keyword, SystemClock.elapsedRealtime())
                    if (command != null) {
                        if (waiting && command != Command.INVALID) status("Orden detectada", 0, true)
                        // Keep SCO through the short acknowledgement, never the microphone.
                        keepRoute = command.kind != Command.Kind.WEATHER
                        return command
                    }
                    if (waiting && !session.waiting) {
                        status(route + "«Hola Pana» detectado · Di tu orden", session.deadline, true)
                    }
                }
                keepRoute = !session.waiting
                return if (session.waiting) null else Command.INVALID
            }
        } finally {
            if (!keepRoute) releaseRoute()
        }
    }
}
