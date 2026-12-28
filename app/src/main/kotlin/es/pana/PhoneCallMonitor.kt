package es.pana

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

// Created, used and closed on Main. Observe phone state across subscriptions without reading numbers.
internal class PhoneCallMonitor private constructor(
    private val context: Context,
    private val telecom: TelecomManager,
) : BroadcastReceiver(), AutoCloseable {
    private val changed = Channel<Unit>(Channel.CONFLATED)
    private var sawOffHook = false

    override fun onReceive(context: Context, intent: Intent) {
        if (isInitialStickyBroadcast || intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        if (intent.getStringExtra(TelephonyManager.EXTRA_STATE) == TelephonyManager.EXTRA_STATE_OFFHOOK) {
            sawOffHook = true
        }
        changed.trySend(Unit)
    }

    @SuppressLint("MissingPermission")
    private fun inCall(): Boolean? {
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            telecom.isInCall
        } catch (_: RuntimeException) {
            null
        }
    }

    suspend fun awaitEnd(
        submittedAt: Long,
        sessionEnd: Long,
        audio: AudioManager,
        allowed: () -> Boolean,
        status: (String) -> Unit,
    ): Boolean {
        val resume = CallResume(submittedAt, sessionEnd)
        var previous: CallResume.State? = null
        while (allowed()) {
            val busy = inCall() ?: return false
            val state = resume.observe(
                SystemClock.elapsedRealtime(), sawOffHook, busy, audio.mode == AudioManager.MODE_NORMAL,
            )
            val message = when (state) {
                CallResume.State.STARTING -> "Esperando el inicio de la llamada…"
                CallResume.State.IN_CALL -> "Escucha en pausa durante la llamada"
                CallResume.State.RECOVERING -> "Recuperando el micrófono…"
                CallResume.State.READY -> return true
                CallResume.State.STOP -> return false
            }
            if (state != previous) status(message)
            previous = state
            val interval = if (state == CallResume.State.RECOVERING) 150L else 1_000L
            withTimeoutOrNull(minOf(interval, sessionEnd - SystemClock.elapsedRealtime())) { changed.receive() }
        }
        return false
    }

    override fun close() {
        context.unregisterReceiver(this)
        changed.close()
    }

    companion object {
        // PHONE_STATE is a protected system broadcast, including on Android 12.
        @SuppressLint("UnspecifiedRegisterReceiverFlag")
        fun start(context: Context): PhoneCallMonitor? {
            val telecom = context.getSystemService(TelecomManager::class.java) ?: return null
            val monitor = PhoneCallMonitor(context, telecom)
            if (monitor.inCall() != false) return null
            val filter = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            try {
                if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(monitor, filter, Context.RECEIVER_EXPORTED)
                else context.registerReceiver(monitor, filter)
            } catch (_: RuntimeException) {
                return null
            }
            // Refuse to associate an already active call with this request.
            if (monitor.inCall() == false) return monitor
            monitor.close()
            return null
        }
    }
}
