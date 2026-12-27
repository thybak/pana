package es.pana

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import kotlinx.coroutines.*
import java.time.LocalTime

// Only packaged in the isolated validation APK. No free-form commands or microphone input.
class AssistantProbe : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val assistant = Sessions.assistant
        val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        val screen = context.getSystemService(PowerManager::class.java)?.isInteractive
        val options = ListeningOptions.load(context)
        val state = Voice.state.value
        val busy = Sessions.audio.owner != null
        resultData = "ready=${assistant != null} locked=$locked screen=$screen active=$busy auto=${(Sessions.audio.owner?.automatic == true)} bt=${state.phase.startsWith("Bluetooth")} enabled=${options.autoHeadset} clock=${options.clockConsent.voice}"
        if (assistant == null || !context.assistantActive()) return
        if (intent.action == "es.pana.CONFIGURE" && !locked && !busy) {
            options.select(ClockProvider.EXTERNAL).copy(lockedClock = true, autoHeadset = true).save(context)
            resultData = "configured"
            return
        }
        if (!locked || screen != false || busy || !options.clockConsent.voice || !options.lockedClock) return
        val command = when (intent.action) {
            "es.pana.TIMER" -> Command.parse("temporizador de cuarenta segundos")
            "es.pana.ALARM" -> LocalTime.now().plusMinutes(2).let {
                Command(Command.Kind.ALARM, number = it.hour * 60 + it.minute)
            }
            else -> return
        }
        val target = context.voiceClockIntent(command)?.component ?: return
        val result = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val reply = assistant.send(command, options.clockConsent, target, "Prueba de Pana")
                result.resultData = "locked=true screen=false kind=${command.kind} value=${command.number} reply=$reply"
            } finally {
                result.finish()
            }
        }
    }
}
