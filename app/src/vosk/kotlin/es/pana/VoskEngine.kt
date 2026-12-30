package es.pana

import android.content.Context
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService

internal fun createSpeechEngine(context: Context): RecognitionEngine = VoskEngine(context)

internal class VoskEngine(context: Context) : RecognitionEngine {
    private val model = Model(StorageService.sync(context, "vosk-model-small-es-0.42", "models"))

    override fun openStream(withWakeDetection: Boolean): RecognitionStream {
        val recognizer = Recognizer(model, RECOGNITION_SAMPLE_RATE.toFloat())
        val detector = try {
            if (withWakeDetection) {
                Recognizer(model, RECOGNITION_SAMPLE_RATE.toFloat(), """["hola pana", "[unk]"]""")
            } else null
        } catch (failure: Throwable) {
            try {
                recognizer.close()
            } catch (cleanup: Throwable) {
                failure.addSuppressed(cleanup)
            }
            throw failure
        }
        return VoskStream(recognizer, detector)
    }

    override fun close() = model.close()

    private class VoskStream(
        private val recognizer: Recognizer,
        private val detector: Recognizer?,
    ) : RecognitionStream {
        override fun accept(samples: ShortArray, count: Int, awaitingWake: Boolean): List<FinalUtterance> {
            val wake = if (awaitingWake) detector else null
            wake?.acceptWaveForm(samples, count)
            if (!recognizer.acceptWaveForm(samples, count)) return emptyList()
            val text = JSONObject(recognizer.result).optString("text")
            // Read the constrained result at the free decoder's boundary.
            val wakeMatched = wake != null && JSONObject(wake.finalResult).optString("text") == "hola pana"
            return listOf(FinalUtterance(text, wakeMatched))
        }

        override fun close() {
            try {
                detector?.close()
            } finally {
                recognizer.close()
            }
        }
    }
}
