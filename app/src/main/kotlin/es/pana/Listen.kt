package es.pana

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.*
import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log
import kotlinx.coroutines.*

class Listen : Service() {
    private var lease: AudioOwner.Lease? = null
    private var sessionJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var cpu: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == "stop") {
            Voice.output = "Sesión detenida."
            lease?.wakeActivation?.close()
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
        val options = ListeningOptions.load(this).forStart(automatic)
        if (options.microphone.needsBluetoothPermission &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            Voice.output = NEARBY_DEVICES_REQUIRED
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
            } catch (route: AudioRouteUnavailable) {
                Voice.output = route.message.orEmpty()
            } catch (_: Exception) {
                Voice.output = if (options.microphone != MicrophonePolicy.PHONE) "Comprueba la conexión de voz Bluetooth y el modelo."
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
                Capture(this@Listen, { createSpeechEngine(this@Listen) }, { !isActive }, ::listening).use { capture ->
                    val session = ListeningSession(wake, options.repeat, options.minutes, SystemClock.elapsedRealtime(), options.lowPower)
                    val headsetAvailable = !wake && options.microphone == MicrophonePolicy.HYBRID &&
                        capture.awaitHeadsetAvailability(session.end)
                    val microphone = options.microphone.forSession(wake, headsetAvailable)
                    val audio = checkNotNull(getSystemService(AudioManager::class.java))
                    val listeningJob = coroutineContext.job
                    val phone = PhoneCalls(this@Listen)
                    val contacts = ContactResolver(this@Listen)
                    var callMonitor: PhoneCallMonitor? = null
                    var callSubmittedAt: Long? = null
                    fun canResumeAfterCall(): Boolean {
                        val current = ListeningOptions.load(this@Listen)
                        return session.anotherTurn(SystemClock.elapsedRealtime()) &&
                            options.resumeAfterCall && current.resumeAfterCall &&
                            options.callConsent.restrictTo(current.callConsent).allows(true, phone.permitted()) &&
                            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
                            (!microphone.needsBluetoothPermission ||
                                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)
                    }
                    suspend fun prepareConfirmationAudio(): Boolean {
                        if (microphone != MicrophonePolicy.HYBRID || capture.hasHeadsetRoute()) return true
                        update("Conectando micrófono Bluetooth…")
                        return withContext(Sessions.dispatcher) {
                            try {
                                capture.prepareHeadsetRoute(session.end)
                            } catch (_: SecurityException) {
                                false
                            }
                        }
                    }
                    suspend fun listenForConfirmation(deadline: Long, binaryReply: Boolean): String? {
                        update("Esperando confirmación por voz…", deadline)
                        return withContext(Sessions.dispatcher) {
                            try {
                                capture.listenForConfirmation(microphone, deadline, binaryReply)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: RuntimeException) {
                                null
                            }
                        }
                    }
                    val calls = VoiceCallCoordinator(
                        resolve = contacts::phone,
                        allowed = {
                            val locked = blocked()
                            (locked || Sessions.foreground.current == null) &&
                                options.callConsent.restrictTo(ListeningOptions.load(this@Listen).callConsent)
                                    .allows(locked, phone.permitted())
                        },
                        availableFor = phone::availableFor,
                        audioReady = { microphone == MicrophonePolicy.PHONE || capture.hasHeadsetRoute() },
                        prepareAudio = ::prepareConfirmationAudio,
                        ask = { question ->
                            update("Confirmación de llamada por voz…")
                            withTimeoutOrNull(session.end - SystemClock.elapsedRealtime()) {
                                SpanishSpeech(this@Listen).speak(question) == null
                            } == true
                        },
                        listen = { listenForConfirmation(it, binaryReply = true) },
                        releaseRoute = capture::releaseRoute,
                        beforeRequest = {
                            if (blocked() && canResumeAfterCall()) {
                                callMonitor = PhoneCallMonitor.start(this@Listen)
                            }
                        },
                        request = { number ->
                            val submitted = phone.request(number)
                            if (submitted && callMonitor != null) callSubmittedAt = SystemClock.elapsedRealtime()
                            submitted
                        },
                        now = SystemClock::elapsedRealtime,
                        sessionEnd = session.end,
                        reportCancellation = { reason ->
                            if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                                Log.d("PanaVoiceCall", "Cancelled: $reason")
                            }
                        },
                    )
                    val clock = ClockCoordinator(
                        context = this@Listen,
                        consent = options.clockConsent,
                        sessionEnd = session.end,
                        prepareAudio = {
                            prepareConfirmationAudio() &&
                                (microphone == MicrophonePolicy.PHONE || capture.hasHeadsetRoute())
                        },
                        ask = { question ->
                            update("Aclarando la hora de la alarma…")
                            SpanishSpeech(this@Listen).speak(question) == null
                        },
                        listen = { listenForConfirmation(it, binaryReply = false) },
                    )
                    val dispatcher = CommandDispatcher(this@Listen, options,
                        { present(it, options) }, ::update, capture::releaseRoute, phone, calls, clock)
                    val focusTiming = PlaybackFocusTiming.forSession(wake, options.pausePlayback)
                    var signalStart = true
                    do {
                        ensureActive()
                        val focus = if (focusTiming != PlaybackFocusTiming.DISABLED) PlaybackFocus(audio) {
                            if (callSubmittedAt == null) listeningJob.cancel()
                        } else null
                        var activated = false
                        val finish = try {
                            if (focusTiming == PlaybackFocusTiming.BEFORE_CAPTURE) {
                                withContext(Dispatchers.Main.immediate) { focus?.request() }
                            }
                            val command = capture.listen(microphone, session, signalStart || !options.pausePlayback) {
                                activated = true
                                if (focusTiming == PlaybackFocusTiming.ON_GREETING) {
                                    withContext(Dispatchers.Main.immediate) { focus?.request() }
                                }
                            } ?: break
                            signalStart = false
                            ensureActive()
                            val endTurn = withContext(Dispatchers.Main.immediate) {
                                val outcome = dispatcher.dispatch(command)
                                present(outcome, options)
                                if (outcome.callSubmitted) focus?.awaitCallHandoff()
                                val submittedAt = callSubmittedAt
                                if (submittedAt != null) {
                                    focus?.close()
                                    val visibleDeadline = if (session.end == Long.MAX_VALUE) 0 else session.end
                                    return@withContext !checkNotNull(callMonitor).awaitEnd(
                                        submittedAt, session.end, audio,
                                        allowed = {
                                            val allowed = canResumeAfterCall()
                                            if (allowed && microphone == MicrophonePolicy.BLUETOOTH &&
                                                !capture.headsetAvailable()
                                            ) {
                                                throw AudioRouteUnavailable("No se pudo recuperar el micrófono Bluetooth.")
                                            }
                                            allowed
                                        },
                                    ) { update(it, visibleDeadline) }
                                }
                                outcome.endSession
                            }
                            signalStart = !endTurn && callSubmittedAt != null
                            endTurn
                        } catch (route: AudioRouteUnavailable) {
                            if (!activated || callSubmittedAt != null) throw route
                            signalStart = false
                            withContext(Dispatchers.Main.immediate) {
                                present(TurnOutcome(route.message.orEmpty(), Cue.ERROR), options)
                            }
                            false
                        } finally {
                            try {
                                capture.releaseRoute()
                            } finally {
                                if (focus != null || callMonitor != null) withContext(NonCancellable + Dispatchers.Main.immediate) {
                                    focus?.close()
                                    callMonitor?.close()
                                    callMonitor = null
                                    callSubmittedAt = null
                                }
                            }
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
        return Notification.Builder(this, "mic").setSmallIcon(R.drawable.ic_notification_pana)
            .setContentTitle("Pana").setContentText(Voice.state.value.phase)
            .setOnlyAlertOnce(true).setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Detener", stop).build())
            .apply {
                if (Review.current != null) {
                    setStyle(Notification.BigTextStyle().bigText(Voice.state.value.phase))
                }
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

    private suspend fun listening(message: String, deadline: Long, cue: ListeningCue?, activation: WakeActivation?) {
        withContext(Dispatchers.Main.immediate) {
            lease?.wakeActivation = activation
            update(message, if (deadline == Long.MAX_VALUE) 0 else deadline, waitingForWake = activation != null)
            if (cue == null) return@withContext
            val activated = cue == ListeningCue.ACTIVATED
            val audio = getSystemService(AudioManager::class.java)
            val stream = if (audio?.mode == AudioManager.MODE_IN_COMMUNICATION && audio.communicationDevice.bluetooth())
                AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
            val player = runCatching { ToneGenerator(stream, 55) }.getOrNull()
            runCatching {
                val pattern = if (activated) longArrayOf(0, 60, 80, 60) else longArrayOf(0, 60)
                getSystemService(VibratorManager::class.java)?.defaultVibrator
                    ?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            }
            try {
                if (player?.startTone(if (activated) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP, 160) == true) {
                    delay(160)
                }
            } finally {
                player?.release()
            }
        }
    }

    private fun update(message: String, deadline: Long = 0, waitingForWake: Boolean = false) {
        Voice.status(message, deadline, waitingForWake)
        getSystemService(NotificationManager::class.java)?.notify(1, notification())
    }

    override fun onDestroy() {
        lease?.wakeActivation?.close()
        if (sessionJob == null) Sessions.audio.release(lease)
        scope.cancel()
        Voice.status("")
        cpu?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
