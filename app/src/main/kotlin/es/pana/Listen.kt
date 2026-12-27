package es.pana

import android.app.*
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.*
import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log
import kotlinx.coroutines.*

class Listen : Service() {
    private var lease: AudioOwner.Lease? = null
    private var sessionJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ui = Handler(Looper.getMainLooper())
    private var tone: ToneGenerator? = null
    private var cpu: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == "stop") {
            Voice.output = "Sesión detenida."
            scope.cancel()
            stopSelf()
            return START_NOT_STICKY
        }
        if (lease != null || !scope.isActive) return START_NOT_STICKY
        val automatic = intent.action == HeadsetReceiver.START
        val fromAssistant = intent.action == DIRECT || (automatic && assistantActive())
        if (intent.action == DIRECT && !assistantActive()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (automatic && !HeadsetReceiver.ready(this)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        lease = Sessions.audio.acquire(automatic, fromAssistant)
        if (lease == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        HeadsetReceiver.dismiss(this)
        val wake = automatic || intent.getBooleanExtra("wake", false)
        val saved = ListeningOptions.load(this)
        val options = if (automatic) saved.copy(minutes = 0, repeat = true, bluetooth = true) else saved
        Voice.status("Preparando modelo local…")
        Voice.output = ""
        try {
            startForeground(1, notification())
        } catch (_: RuntimeException) {
            Voice.output = "Abre Pana para iniciar el micrófono."
            stopSelf()
            return START_NOT_STICKY
        }
        cpu = checkNotNull(getSystemService(PowerManager::class.java))
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Pana:voice")
            .apply { setReferenceCounted(false) }
        sessionJob = scope.launch {
            try {
                runSession(wake, options)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Voice.output = if (options.bluetooth) "Comprueba la conexión de voz Bluetooth y el modelo."
                    else "No se pudo completar la sesión. Comprueba el modelo y el micrófono."
            } catch (_: LinkageError) {
                Voice.output = "No se pudo cargar el motor de voz local."
            } finally {
                Sessions.audio.release(lease)
                if (scope.isActive) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun runSession(wake: Boolean, options: ListeningOptions) = coroutineScope {
        val renewal = launch {
            while (isActive) {
                cpu?.acquire(10 * 60_000L)
                delay(9 * 60_000L)
            }
        }
        try {
            withContext(Sessions.dispatcher) {
                Capture(this@Listen, { !isActive }, ::listening).use { capture ->
                    val session = ListeningSession(wake, options.repeat, options.minutes, SystemClock.elapsedRealtime(), options.lowPower)
                    val phone = PhoneCalls(this@Listen)
                    val contacts = ContactResolver(this@Listen)
                    val calls = VoiceCallCoordinator(
                        resolve = contacts::phone,
                        allowed = {
                            val locked = blocked()
                            (locked || Sessions.foreground.current == null) &&
                                options.callConsent.restrictTo(ListeningOptions.load(this@Listen).callConsent)
                                    .allows(locked, phone.permitted())
                        },
                        availableFor = phone::availableFor,
                        audioReady = { !options.bluetooth || capture.hasHeadsetRoute() },
                        ask = { question ->
                            update("Confirmación de llamada por voz…")
                            withTimeoutOrNull(session.end - SystemClock.elapsedRealtime()) {
                                SpanishSpeech(this@Listen).speak(question) == null
                            } == true
                        },
                        listen = { deadline ->
                            update("Esperando confirmación por voz…", deadline)
                            withContext(Sessions.dispatcher) {
                                try {
                                    capture.listenForConfirmation(options.bluetooth, deadline)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: RuntimeException) {
                                    null
                                }
                            }
                        },
                        releaseRoute = capture::releaseRoute,
                        request = phone::request,
                        now = SystemClock::elapsedRealtime,
                        sessionEnd = session.end,
                        reportCancellation = { reason ->
                            if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                                Log.d("PanaVoiceCall", "Cancelled: $reason")
                            }
                        },
                    )
                    val dispatcher = CommandDispatcher(this@Listen, options,
                        { present(it, options) }, ::update, capture::releaseRoute, phone, calls)
                    do {
                        ensureActive()
                        val command = capture.listen(options.bluetooth, session) ?: break
                        ensureActive()
                        val finish = try {
                            withContext(Dispatchers.Main.immediate) {
                                val outcome = dispatcher.dispatch(command)
                                present(outcome, options)
                                outcome.endSession
                            }
                        } finally {
                            capture.releaseRoute()
                        }
                        if (finish) break
                    } while (session.anotherTurn(SystemClock.elapsedRealtime()))
                }
            }
        } finally {
            renewal.cancel()
        }
    }

    private fun notification(): Notification {
        val manager = checkNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel("mic", "Sesión de voz", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, Listen::class.java).setAction("stop"),
            PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, Main::class.java)
            .setAction(Review.current?.action).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "mic").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Pana").setContentText(Voice.state.value.phase)
            .setOnlyAlertOnce(true).setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Detener", stop).build())
            .apply {
                if (Voice.state.value.deadline > 0) {
                    setWhen(System.currentTimeMillis() + Voice.state.value.deadline - SystemClock.elapsedRealtime())
                    setUsesChronometer(true)
                    setChronometerCountDown(true)
                }
            }.build()
    }

    private suspend fun present(outcome: TurnOutcome, options: ListeningOptions) {
        Voice.output = outcome.message
        if (!blocked() && outcome.message.isNotBlank()) {
            android.widget.Toast.makeText(applicationContext, outcome.message, android.widget.Toast.LENGTH_SHORT).show()
        }
        if (outcome.read || (outcome.cue != null && options.feedback)) {
            if (outcome.cue == null) update("Leyendo la respuesta…")
            val error = SpanishSpeech(this).speak(outcome.message) ?: return
            Voice.output = "$error\n${outcome.message}"
        }
        outcome.cue?.let { signal(it) }
    }

    private suspend fun signal(cue: Cue) {
        val stream = if ((getSystemService(AudioManager::class.java)?.communicationDevice).bluetooth())
            AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
        val sound = when (cue) {
            Cue.ERROR -> ToneGenerator.TONE_PROP_NACK
            Cue.REVIEW -> ToneGenerator.TONE_PROP_BEEP2
            Cue.SENT -> ToneGenerator.TONE_PROP_BEEP
            Cue.SCHEDULED -> ToneGenerator.TONE_PROP_PROMPT
        }
        val player = runCatching { ToneGenerator(stream, 55) }.getOrNull() ?: return
        try {
            if (cue == Cue.SCHEDULED || cue == Cue.SENT) {
                delay(200)
                repeat(if (cue == Cue.SCHEDULED) 3 else 2) {
                    player.startTone(sound, 150)
                    delay(240)
                }
                delay(250)
            } else {
                player.startTone(sound, 350)
                delay(400)
            }
        } finally {
            player.release()
        }
    }

    private fun listening(message: String, deadline: Long, activated: Boolean) {
        ui.post {
            if (!scope.isActive) return@post
            update(message, if (deadline == Long.MAX_VALUE) 0 else deadline)
            runCatching {
                val player = tone ?: ToneGenerator(AudioManager.STREAM_MUSIC, 55).also { tone = it }
                player.startTone(if (activated) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP, 160)
            }
            runCatching {
                val pattern = if (activated) longArrayOf(0, 60, 80, 60) else longArrayOf(0, 60)
                getSystemService(VibratorManager::class.java)?.defaultVibrator
                    ?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            }
        }
    }

    private fun update(message: String, deadline: Long = 0) {
        Voice.status(message, deadline)
        getSystemService(NotificationManager::class.java)?.notify(1, notification())
    }

    override fun onDestroy() {
        if (sessionJob == null) Sessions.audio.release(lease)
        scope.cancel()
        ui.removeCallbacksAndMessages(null)
        tone?.release()
        Voice.status("")
        cpu?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
