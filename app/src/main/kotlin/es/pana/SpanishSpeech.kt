package es.pana

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

// Keep apostrophes within names like O'Connor and D’Angelo.
private val speechQuotes = Regex("""["«»‹›“”„‟‘‚‛]|(?<![\p{L}\p{M}])['’]|['’](?!\p{L})""")

internal class SpanishSpeech(context: Context) {
    private val app = context.applicationContext

    suspend fun speak(text: String): String? = runSpeech(text.replace(speechQuotes, "")).ifEmpty { null }

    suspend fun diagnose(): String = runSpeech(null)

    // A null text checks the engine and voice without sending any text for synthesis.
    private suspend fun runSpeech(text: String?): String {
        // Each attempt owns its callbacks, even when initialization completes synchronously.
        val initialized = CompletableDeferred<Int>()
        var engine: TextToSpeech? = null
        var info = ""
        try {
            val tts = TextToSpeech(app) { initialized.complete(it) }
            engine = tts
            val preferred = tts.defaultEngine
            if (preferred != null) info = "Motor preferido: $preferred. "
            when (withTimeoutOrNull(8_000) { initialized.await() }) {
                null -> return info + "El motor no responde. Reinícialo o selecciona otro."
                TextToSpeech.SUCCESS -> Unit
                else -> return info + if (tts.engines.isNullOrEmpty()) {
                    "No hay motor de voz disponible. Instala uno con voces locales en español."
                } else {
                    "No se pudo iniciar el motor de voz. Revisa el motor seleccionado en Ajustes."
                }
            }

            val spanish = tts.voices.orEmpty().filter { it.locale.language == "es" }
            if (spanish.isEmpty()) return info + "El motor no ofrece español. Selecciona otro motor con voz local en español."
            val local = spanish.filterNot { it.isNetworkConnectionRequired }
            if (local.isEmpty()) return info + "Las voces en español requieren internet. Instala una voz local."
            val installed = local.filterNot {
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features.orEmpty()
            }
            if (installed.isEmpty()) return info + "Descarga los datos de voz en español en Ajustes."
            val preferredVoice = tts.voice
            val selected = installed.sortedByDescending { it == preferredVoice }.firstOrNull {
                tts.setVoice(it) == TextToSpeech.SUCCESS && tts.voice == it
            } ?: return info + "No se pudo activar la voz local. Prueba otra voz en español."
            if (text == null) {
                return info + "Voz local disponible: ${selected.name} (${selected.locale.toLanguageTag()})."
            }
            currentCoroutineContext().ensureActive()
            val audio = app.getSystemService(AudioManager::class.java)
            if (audio?.mode == AudioManager.MODE_IN_COMMUNICATION && audio.communicationDevice.bluetooth()) {
                tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            }
            val result = withTimeoutOrNull(30_000) { play(tts, text) }
                ?: "La lectura tardó demasiado. Prueba otra voz local."
            return if (result.isEmpty()) result else info + result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            return info + "Falló el motor de voz. Revisa su configuración o selecciona otro."
        } finally {
            initialized.cancel()
            runCatching { engine?.stop() }
            runCatching { engine?.shutdown() }
        }
    }

    private suspend fun play(engine: TextToSpeech, text: String): String {
        val finished = CompletableDeferred<String>()
        val listener = object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { finished.complete("") }
            override fun onStop(id: String?, interrupted: Boolean) {
                finished.complete("Lectura interrumpida. Vuelve a intentarlo.")
            }
            @Deprecated("Required by UtteranceProgressListener")
            override fun onError(id: String?) = onError(id, TextToSpeech.ERROR)
            override fun onError(id: String?, errorCode: Int) {
                finished.complete(when (errorCode) {
                    TextToSpeech.ERROR_NOT_INSTALLED_YET -> "Termina de descargar la voz en español."
                    TextToSpeech.ERROR_OUTPUT -> "No se pudo reproducir el audio. Revisa la salida de sonido."
                    else -> "No se pudo leer el texto. Prueba otra voz local."
                })
            }
        }
        try {
            if (engine.setOnUtteranceProgressListener(listener) != TextToSpeech.SUCCESS ||
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pana") != TextToSpeech.SUCCESS
            ) return "El motor rechazó la lectura. Prueba otra voz local."
            return finished.await()
        } finally {
            finished.cancel()
        }
    }
}

@Composable
internal fun SpeechSettings(enabled: Boolean) {
    Text("Voz en español", style = MaterialTheme.typography.titleLarge)
    if (!enabled) {
        Text("Detén la sesión para comprobar la voz.")
        return
    }
    val context = LocalContext.current
    val speech = remember(context) { SpanishSpeech(context) }
    var test by remember { mutableStateOf<Boolean?>(null) }
    var status by remember { mutableStateOf("") }
    LaunchedEffect(test) {
        val play = test ?: return@LaunchedEffect
        status = if (play) {
            speech.speak("Hola, soy Pana. Esta es mi voz en español.") ?: "Prueba de voz terminada."
        } else speech.diagnose()
        test = null
    }
    if (test != null) Text("Comprobando la voz…") else if (status.isNotEmpty()) Text(status)
    OutlinedButton({ test = false }, enabled = test == null) { Text("Comprobar voz local") }
    OutlinedButton({ test = true }, enabled = test == null) { Text("Probar voz") }
    TextButton({
        status = "Busca «Síntesis de voz» en los ajustes de Android."
        for (action in listOf("com.android.settings.TTS_SETTINGS", Settings.ACTION_SETTINGS)) {
            try {
                context.startActivity(Intent(action))
                return@TextButton
            } catch (_: RuntimeException) {
                // Some Android builds omit or restrict the speech settings activity.
            }
        }
    }, enabled = test == null) { Text("Abrir ajustes de voz de Android") }
}
