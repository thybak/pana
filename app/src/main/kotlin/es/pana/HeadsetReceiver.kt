package es.pana

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

// The headset profile broadcast is exempt from implicit broadcast limits.
class HeadsetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED) return
        when (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)) {
            BluetoothProfile.STATE_DISCONNECTED -> {
                dismiss(context)
                if (Sessions.audio.owner?.automatic == true) context.stopService(Intent(context, Listen::class.java))
            }
            BluetoothProfile.STATE_CONNECTED -> {
                if (Sessions.audio.owner != null || !ready(context)) return
                val start = Intent(context, Listen::class.java).setAction(START)
                if ((Sessions.foreground.current != null && !context.blocked()) || context.assistantActive()) {
                    try {
                        context.startForegroundService(start)
                        return
                    } catch (_: RuntimeException) {
                        // The activity may have paused while Android processed the event.
                    }
                }
                val tap = PendingIntent.getForegroundService(context, ID, start, PendingIntent.FLAG_IMMUTABLE)
                val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))
                manager.createNotificationChannel(NotificationChannel("headset", "Auriculares conectados",
                    NotificationManager.IMPORTANCE_DEFAULT))
                manager.notify(ID, Notification.Builder(context, "headset")
                    .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                    .setContentTitle("Pana · Auriculares conectados")
                    .setContentText("Toca para escuchar «Hola Pana» sin límite")
                    .setContentIntent(tap).setAutoCancel(true).build())
            }
        }
    }

    companion object {
        internal const val START = "es.pana.HEADSET"
        private const val ID = 2

        internal fun dismiss(context: Context) {
            context.getSystemService(NotificationManager::class.java)?.cancel(ID)
        }

        internal fun ready(context: Context): Boolean {
            if (!ListeningOptions.load(context).autoHeadset ||
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED ||
                (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED)
            ) return false
            val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))
            if (!manager.areNotificationsEnabled() ||
                manager.getNotificationChannel("mic")?.importance == NotificationManager.IMPORTANCE_NONE
            ) return false
            return runCatching {
                context.getSystemService(BluetoothManager::class.java)?.adapter
                    ?.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothAdapter.STATE_CONNECTED
            }.getOrDefault(false)
        }
    }
}
