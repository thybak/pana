package es.pana

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.media.*
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService

private const val RATE = 16_000
private const val MONO = AudioFormat.CHANNEL_IN_MONO
private const val PCM = AudioFormat.ENCODING_PCM_16BIT

internal fun AudioDeviceInfo?.bluetooth() =
    this?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || this?.type == AudioDeviceInfo.TYPE_BLE_HEADSET

internal enum class ListeningCue { START, ACTIVATED }

private enum class Input { DEFAULT, PHONE, HEADSET }

internal const val NEARBY_DEVICES_REQUIRED = "Abre Pana y concede el permiso de Dispositivos cercanos."

internal class Capture(
    private val context: Context,
    private val cancelled: () -> Boolean,
    private val status: suspend (String, Long, ListeningCue?, WakeActivation?) -> Unit,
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

    // The recognition bridge leaves input routing to Android.
    suspend fun listen(
        policy: MicrophonePolicy?,
        budget: ListeningSession,
        signalStart: Boolean = true,
        activated: suspend () -> Unit = {},
    ): Command? {
        if (cancelled()) return Command.INVALID
        val session = budget.turn()
        if (SystemClock.elapsedRealtime() >= session.deadline) return null
        val hybrid = policy == MicrophonePolicy.HYBRID && session.waiting
        val input = when {
            policy == null -> Input.DEFAULT
            policy == MicrophonePolicy.PHONE || hybrid -> Input.PHONE
            else -> Input.HEADSET
        }
        var keepRoute = false
        try {
            if (input == Input.HEADSET && !prepareHeadsetRoute(session.deadline)) {
                if (cancelled() || SystemClock.elapsedRealtime() >= session.deadline) return null
                throw AudioRouteUnavailable("No se pudo conectar el micrófono Bluetooth.")
            }
            val first = record(session, input, budget.useKeywordDecoder, hybrid, activated,
                if (signalStart) ListeningCue.START else null)
            val command = if (first == null && !session.waiting && !cancelled() &&
                (hybrid || session.activatedExplicitly)
            ) {
                if (SystemClock.elapsedRealtime() >= session.deadline) return Command.INVALID
                val preparing = if (hybrid) "Conectando micrófono Bluetooth…" else "Preparando el micrófono…"
                status(preparing, session.deadline, null, null)
                if (session.activatedExplicitly) activated()
                if (hybrid) {
                    if (!prepareHeadsetRoute(session.deadline)) {
                        if (cancelled()) return null
                        throw AudioRouteUnavailable("No se pudo conectar el micrófono Bluetooth a tiempo.")
                    }
                }
                record(session, if (hybrid) Input.HEADSET else input, keywordDecoder = false, switchOnGreeting = false,
                    activated = activated, cue = ListeningCue.ACTIVATED)
            } else first
            keepRoute = command != null && command.kind != Command.Kind.WEATHER
            return command
        } finally {
            if (!keepRoute) releaseRoute()
        }
    }

    suspend fun awaitHeadsetAvailability(deadline: Long): Boolean {
        if (headsetAvailable()) return true
        // A gesture can arrive before Android publishes the communication device.
        delay(minOf(500L, deadline - SystemClock.elapsedRealtime()))
        return headsetAvailable()
    }

    fun headsetAvailable(): Boolean {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            throw AudioRouteUnavailable(NEARBY_DEVICES_REQUIRED)
        }
        if (audio.availableCommunicationDevices.any { it.bluetooth() }) return true
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        return adapter.getProfileConnectionState(BluetoothProfile.HEADSET) != BluetoothAdapter.STATE_DISCONNECTED ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                adapter.getProfileConnectionState(BluetoothProfile.LE_AUDIO) != BluetoothAdapter.STATE_DISCONNECTED)
    }

    suspend fun prepareHeadsetRoute(deadline: Long): Boolean {
        if (routing) return hasHeadsetRoute()
        val limit = minOf(deadline, SystemClock.elapsedRealtime() + 5_000)
        var acquired = false
        try {
            while (!cancelled() && SystemClock.elapsedRealtime() < limit) {
                if (routing) {
                    if (hasHeadsetRoute()) {
                        acquired = true
                        return true
                    }
                } else {
                    val device = audio.availableCommunicationDevices.firstOrNull { it.bluetooth() }
                    if (device != null) {
                        audio.mode = AudioManager.MODE_IN_COMMUNICATION
                        routing = true
                        headsetId = device.id
                        if (!audio.setCommunicationDevice(device)) return false
                        continue
                    }
                }
                delay(100)
            }
            return false
        } finally {
            if (!acquired) releaseRoute()
        }
    }

    // Reuse the model and the selected headset, but never reuse the command decoder or mic.
    fun listenForConfirmation(policy: MicrophonePolicy?, deadline: Long): String? {
        val input = when (policy) {
            MicrophonePolicy.PHONE -> Input.PHONE
            null -> Input.DEFAULT
            else -> Input.HEADSET
        }
        fun valid() = !cancelled() && SystemClock.elapsedRealtime() < deadline &&
            (input != Input.HEADSET || hasHeadsetRoute())
        if (!valid()) return null
        val recognizer = Recognizer(model, RATE.toFloat())
        try {
            return withMic(input) { mic ->
                val buffer = ShortArray(1600)
                if (!awaitInput(mic, input, deadline, buffer)) return@withMic null
                while (valid()) {
                    val count = mic.read(buffer, 0, buffer.size)
                    if (count <= 0 || !valid() || !matchesInput(mic, input)) return@withMic null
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

    // Entry points check RECORD_AUDIO and Listen checks BLUETOOTH_CONNECT for headset routing.
    @SuppressLint("MissingPermission")
    private inline fun <T> withMic(input: Input, read: (AudioRecord) -> T): T {
        val source = if (input == Input.HEADSET) MediaRecorder.AudioSource.VOICE_COMMUNICATION
            else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val mic = AudioRecord(source, RATE, MONO, PCM, maxOf(RATE, AudioRecord.getMinBufferSize(RATE, MONO, PCM)))
        try {
            if (input == Input.PHONE) {
                val builtIn = audio.getDevices(AudioManager.GET_DEVICES_INPUTS)
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                if (builtIn == null || !mic.setPreferredDevice(builtIn)) {
                    throw AudioRouteUnavailable("No se pudo seleccionar el micrófono del móvil.")
                }
            }
            mic.startRecording()
            return read(mic)
        } finally {
            mic.release()
        }
    }

    private fun matchesInput(mic: AudioRecord, input: Input): Boolean = when (input) {
        Input.HEADSET -> hasHeadsetRoute() && mic.routedDevice.bluetooth()
        Input.PHONE -> mic.routedDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_MIC
        Input.DEFAULT -> true
    }

    private fun awaitInput(mic: AudioRecord, input: Input, deadline: Long, buffer: ShortArray): Boolean {
        val limit = minOf(deadline, SystemClock.elapsedRealtime() + 2_000)
        while (!cancelled() && SystemClock.elapsedRealtime() < limit) {
            if (matchesInput(mic, input)) return true
            if (mic.read(buffer, 0, buffer.size) <= 0) break
        }
        return false
    }

    private suspend fun record(
        session: VoiceSession,
        input: Input,
        keywordDecoder: Boolean,
        switchOnGreeting: Boolean,
        activated: suspend () -> Unit,
        cue: ListeningCue?,
    ): Command? {
        val activation = if (session.waiting) WakeActivation(session.deadline) else null
        val recognizer = Recognizer(model, RATE.toFloat())
        try {
            val detector = if (keywordDecoder) Recognizer(model, RATE.toFloat(), """["hola pana", "[unk]"]""") else null
            try {
                return withMic(input) { mic ->
                    try {
                        readCommand(mic, recognizer, detector, session, input, switchOnGreeting, activated, cue, activation)
                    } finally {
                        activation?.close()
                    }
                }
            } finally {
                detector?.close()
            }
        } finally {
            recognizer.close()
        }
    }

    private suspend fun readCommand(
        mic: AudioRecord,
        recognizer: Recognizer,
        detector: Recognizer?,
        session: VoiceSession,
        input: Input,
        switchOnGreeting: Boolean,
        activated: suspend () -> Unit,
        cue: ListeningCue?,
        activation: WakeActivation?,
    ): Command? {
        val buffer = ShortArray(1600)
        val routeError = when (input) {
            Input.HEADSET -> "Se perdió el micrófono Bluetooth."
            Input.PHONE -> "Se perdió el micrófono del móvil."
            Input.DEFAULT -> "Se perdió el micrófono."
        }
        if (!awaitInput(mic, input, session.deadline, buffer)) {
            if (cancelled()) return null
            if (SystemClock.elapsedRealtime() >= session.deadline) return if (session.waiting) null else Command.INVALID
            throw AudioRouteUnavailable(routeError)
        }
        val route = when (input) {
            Input.HEADSET -> "Bluetooth · "
            Input.PHONE -> "Micrófono del móvil · "
            Input.DEFAULT -> ""
        }
        val order = route + "«Hola Pana» detectado · Di tu orden"
        val message = when {
            session.waiting -> route + "Esperando «Hola Pana»"
            cue == ListeningCue.ACTIVATED && !session.activatedExplicitly -> order
            else -> route + "Di tu orden"
        }
        status(message, session.deadline, cue, activation)
        while (!cancelled() && SystemClock.elapsedRealtime() < session.deadline) {
            val count = mic.read(buffer, 0, buffer.size)
            if (cancelled()) return null
            if (count <= 0 || !matchesInput(mic, input)) throw AudioRouteUnavailable(routeError)
            // Reopen the recorder and recognizer to discard all pre-activation audio.
            if (activation?.consume() == true && session.activate(SystemClock.elapsedRealtime(), explicit = true)) {
                return null
            }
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
                if (waiting) {
                    activation?.close()
                    activated()
                    if (command != Command.INVALID) status("Orden detectada", 0, ListeningCue.ACTIVATED, null)
                }
                return command
            }
            if (waiting && !session.waiting) {
                activation?.close()
                activated()
                if (switchOnGreeting) return null
                status(order, session.deadline, ListeningCue.ACTIVATED, null)
            }
        }
        return if (session.waiting) null else Command.INVALID
    }
}

internal class AudioRouteUnavailable(message: String) : RuntimeException(message)
