package es.pana

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Removes the old clock's artifacts after an APK update, including before first unlock. */
class RetiredClockCleanup : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val storage = context.createDeviceProtectedStorageContext()
        val pendingIds = storage.getSharedPreferences("clock", Context.MODE_PRIVATE).all.keys
        val alarms = checkNotNull(context.getSystemService(AlarmManager::class.java))
        for (id in pendingIds) {
            // Match the old broadcast without recreating it or requiring the old receiver.
            val fire = Intent("es.pana.FIRE").setClassName(context.packageName, "es.pana.ClockReceiver")
                .setData(Uri.fromParts("clock", id, null))
            val operation = PendingIntent.getBroadcast(
                context, 0, fire, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
            ) ?: continue
            alarms.cancel(operation)
            operation.cancel()
        }

        // Deleting the channels also dismisses their notifications, including alerts already ringing.
        val notifications = checkNotNull(context.getSystemService(NotificationManager::class.java))
        notifications.deleteNotificationChannel("clock_pending")
        notifications.deleteNotificationChannel("clock_ring")
        storage.deleteSharedPreferences("clock")
    }
}
