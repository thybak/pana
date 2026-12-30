package es.pana

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.view.WindowManager
import android.widget.TextView

internal fun Context.assistantActive() = VoiceInteractionService.isActiveService(
    this, ComponentName(this, PanaAssistant::class.java)
)

// Keep the system binding lightweight. Only the current audio owner loads a recognition model.
class PanaAssistant : VoiceInteractionService() {
    internal class Request(
        val command: Command,
        val consent: ClockConsent,
        val target: ComponentName,
        val label: String?,
        launchDeadline: Long,
    ) {
        val exchange = ClockRequest(target.packageName, launchDeadline, SystemClock::elapsedRealtime)
    }

    internal var pending: Request? = null
        private set

    override fun onReady() {
        super.onReady()
        setDisabledShowContext(VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
        Sessions.assistant = this
    }

    override fun onLaunchVoiceAssistFromKeyguard() {
        if (!assistantActive() || Sessions.activationCheck.receive()) return
        if (handleActiveAudio()) return
        startActivity(Intent(this, LockedAssist::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    internal fun listenOnce() {
        if (!assistantActive() || Sessions.activationCheck.receive()) return
        if (handleActiveAudio() || pending != null) return
        if (!hasAssistantMicrophone() || !hasVoiceNotifications()) {
            Voice.output = "Abre Pana y concede micrófono y notificaciones."
            return
        }
        try {
            startForegroundService(Intent(this, Listen::class.java).setAction(DIRECT))
        } catch (_: RuntimeException) {
            Voice.output = "Abre Pana para iniciar la escucha."
        }
    }

    private fun handleActiveAudio(): Boolean {
        val owner = Sessions.audio.owner ?: return false
        if (pending == null && hasAssistantMicrophone() && hasVoiceNotifications()) owner.activateWake()
        return true
    }

    internal fun readyForClock() = Sessions.assistant === this && pending == null && assistantActive()

    internal suspend fun send(
        command: Command,
        consent: ClockConsent,
        target: ComponentName,
        label: String? = null,
        launchDeadline: Long = Long.MAX_VALUE,
    ): ClockReply {
        if (!readyForClock()) return ClockReply.UNAVAILABLE
        val request = Request(command, consent, target, label, launchDeadline)
        pending = request
        try {
            return request.exchange.run { token ->
                showSession(Bundle().apply { putString(TOKEN, token) }, 0)
            }
        } finally {
            if (pending === request) pending = null
        }
    }

    private fun disconnect() {
        pending?.exchange?.end()
        if (Sessions.assistant === this) {
            Sessions.assistant = null
            Sessions.activationCheck.clear()
            if (Sessions.audio.owner?.assistant == true) stopService(Intent(this, Listen::class.java))
        }
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    override fun onShutdown() {
        disconnect()
        super.onShutdown()
    }
}

internal const val DIRECT = "es.pana.DIRECT"
private const val TOKEN = "es.pana.REQUEST"

internal fun Context.hasAssistantMicrophone() =
    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

internal fun Context.hasVoiceNotifications(): Boolean {
    val notices = getSystemService(NotificationManager::class.java)
    return notices?.areNotificationsEnabled() == true &&
        notices.getNotificationChannel("mic")?.importance != NotificationManager.IMPORTANCE_NONE
}

class LockedAssist : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!assistantActive()) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(TextView(this).apply { text = "Pana · Escucha por voz" })
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        Sessions.assistant?.listenOnce()
        finish()
    }
}

class PanaSessions : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = PanaSession(this)
}

internal class PanaSession(context: Context) : VoiceInteractionSession(context) {
    private var current: ClockRequest? = null
    private var closed = false

    private fun closeSession() {
        if (closed) return
        closed = true
        current = null
        runCatching { finish() }
    }

    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        setUiEnabled(false)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        if (closed || current != null) return
        val assistant = Sessions.assistant
        val token = args?.getString(TOKEN)
        if (token == null) {
            try {
                if (args?.containsKey(TOKEN) != true) assistant?.listenOnce()
            } finally {
                closeSession()
            }
            return
        }
        val request = assistant?.pending ?: return closeSession()
        val exchange = request.exchange
        if (!exchange.claim(token, ::closeSession)) return closeSession()
        current = exchange
        var intent: Intent? = null
        exchange.launchIfAllowed({
            intent = context.voiceClockIntent(request.command, request.target)
            request.label?.let { intent?.putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, it) }
            val clock = request.consent.restrictTo(ListeningOptions.load(context).clockConsent)
            intent != null && Sessions.assistant === assistant && context.assistantActive() &&
                clock.allows(context.blocked())
        }) {
            try {
                startVoiceActivity(checkNotNull(intent))
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }

    override fun onRequestCompleteVoice(request: CompleteVoiceRequest) {
        val caller = request.callingPackage
        runCatching { request.sendCompleteResult(null) }
        current?.reply(caller, true)
    }

    override fun onRequestAbortVoice(request: AbortVoiceRequest) {
        val caller = request.callingPackage
        runCatching { request.sendAbortResult(null) }
        current?.reply(caller, false)
    }

    override fun onTaskFinished(intent: Intent, taskId: Int) {
        current?.taskFinished()
    }

    override fun onDestroy() {
        closed = true
        current?.end()
        current = null
        super.onDestroy()
    }
}
