package es.pana

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import kotlinx.coroutines.*

// Private, single-turn bridge. Recognition never dispatches commands.
class LocalRecognition : RecognitionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    override fun onStartListening(recognizerIntent: Intent, listener: Callback) {
        val lease = Sessions.audio.acquire()
        if (lease == null) {
            listener.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
            return
        }
        job = scope.launch {
            try {
                var result: String? = null
                withContext(Sessions.dispatcher) {
                    Capture(
                        this@LocalRecognition,
                        openEngine = { createSpeechEngine(this@LocalRecognition) },
                        cancelled = { !isActive },
                        status = { _, _, _, _ -> listener.readyForSpeech(Bundle()) },
                        transcript = { result = it },
                    ).use {
                        it.listen(null, ListeningSession(false, false, 0, SystemClock.elapsedRealtime()))
                    }
                }
                val text = result
                if (text == null) listener.error(SpeechRecognizer.ERROR_NO_MATCH)
                else listener.results(Bundle().apply {
                    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                runCatching { listener.error(SpeechRecognizer.ERROR_AUDIO) }
            } catch (_: LinkageError) {
                runCatching { listener.error(SpeechRecognizer.ERROR_AUDIO) }
            } finally {
                Sessions.audio.release(lease)
            }
        }
    }

    override fun onStopListening(listener: Callback) {
        job?.cancel()
        listener.error(SpeechRecognizer.ERROR_NO_MATCH)
    }

    override fun onCancel(listener: Callback) { job?.cancel() }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
