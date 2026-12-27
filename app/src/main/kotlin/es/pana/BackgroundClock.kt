package es.pana

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.compose.ui.platform.LocalView
import org.json.JSONObject
import java.time.ZoneId
import java.util.UUID

private const val PENDING = "clock_pending"
private const val RING = "clock_ring"
private const val FIRE = "es.pana.FIRE"
private const val CANCEL = "es.pana.CANCEL"

class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        BackgroundClock.receive(context, intent)
    }
}

internal object BackgroundClock {
    @Synchronized
    fun schedule(context: Context, command: Command): String? = runCatching {
        if (ACCEPT_NEW_INTERNAL_ALERTS) ClockStore(context).schedule(command) else null
    }.getOrNull()

    @Synchronized
    fun receive(context: Context, intent: Intent) {
        val store = ClockStore(context)
        val id = intent.data?.schemeSpecificPart
        when (intent.action) {
            FIRE -> if (id != null) store.fire(id)
            CANCEL -> if (id != null) store.cancel(id)
            Intent.ACTION_MY_PACKAGE_REPLACED -> store.restore(refreshTimerWall = false)
            Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> store.restore()
        }
    }
}

private fun operation(context: Context, action: String, id: String) =
    Intent(context, ClockReceiver::class.java).setAction(action).setData(Uri.fromParts("clock", id, null))

private class ClockStore(private val context: Context) {
    // Only opaque IDs and deadlines are available before first unlock.
    val prefs = context.createDeviceProtectedStorageContext().getSharedPreferences("clock", Context.MODE_PRIVATE)
    val alarms = checkNotNull(context.getSystemService(AlarmManager::class.java))
    private val notifications = checkNotNull(context.getSystemService(NotificationManager::class.java))
    private fun now() = ClockReading(
        System.currentTimeMillis(), SystemClock.elapsedRealtime(),
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT), ZoneId.systemDefault()
    )

    fun channelsEnabled(): Boolean {
        notifications.createNotificationChannel(
            NotificationChannel(PENDING, "Reloj pendiente", NotificationManager.IMPORTANCE_LOW)
        )
        notifications.createNotificationChannel(
            NotificationChannel(RING, "Alarmas y temporizadores", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(Settings.System.DEFAULT_ALARM_ALERT_URI,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                enableVibration(true)
            }
        )
        val ring = notifications.getNotificationChannel(RING)
        return notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(PENDING).importance > NotificationManager.IMPORTANCE_NONE &&
            ring.importance >= NotificationManager.IMPORTANCE_DEFAULT && ring.sound != null
    }

    fun entries() = prefs.all.mapValues { (_, value) ->
        val json = JSONObject(value as String)
        ClockDeadline(json.getLong("wall"), if (json.has("elapsed")) json.getLong("elapsed") else null,
            json.getInt("boot"))
    }

    private fun save(id: String, deadline: ClockDeadline) = prefs.edit().putString(id, JSONObject()
        .put("wall", deadline.wall).put("elapsed", deadline.elapsed).put("boot", deadline.boot).toString()).commit()

    private fun broadcast(id: String, action: String) =
        PendingIntent.getBroadcast(context, 0, operation(context, action, id), PendingIntent.FLAG_IMMUTABLE)

    fun schedule(command: Command): String? {
        val time = now()
        val deadline = ClockDeadline.create(command, time) ?: return null
        if (!alarms.canScheduleExactAlarms() || !channelsEnabled()) return null
        val active = entries()
        if (active.size >= 8 || active.values.any { it == deadline }) return null
        val id = UUID.randomUUID().toString()
        try {
            if (!save(id, deadline)) {
                cancel(id)
                return null
            }
            arm(id, deadline)
            post(id, deadline, false)
        } catch (failure: RuntimeException) {
            cancel(id)
            throw failure
        }
        return "${deadline.label(time.zone)} en Pana."
    }

    private fun arm(id: String, deadline: ClockDeadline) {
        if (!alarms.canScheduleExactAlarms()) throw SecurityException()
        val fire = broadcast(id, FIRE)
        if (deadline.elapsed == null) {
            val show = PendingIntent.getActivity(context, 0, Intent(context, Main::class.java),
                PendingIntent.FLAG_IMMUTABLE)
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(deadline.wall, show), fire)
        } else {
            alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline.elapsed, fire)
        }
    }

    fun restore(refreshTimerWall: Boolean = true) {
        val pending = entries()
        if (pending.isEmpty()) return
        val time = now()
        val enabled = channelsEnabled()
        pending.forEach { (id, stored) ->
            val recovered = stored.restore(time)
            when {
                recovered.wall < time.wall - 300_000 -> cancel(id)
                recovered.wall <= time.wall -> fire(id)
                else -> {
                    // Replacement removes notifications but does not change the clock.
                    val deadline = if (refreshTimerWall || stored.boot != time.boot) recovered else stored
                    if (stored != deadline) save(id, deadline)
                    if (alarms.canScheduleExactAlarms()) {
                        try {
                            arm(id, deadline)
                            if (enabled) post(id, deadline, false)
                        } catch (_: SecurityException) {
                            // Access revoked during recovery. Retry on the next grant.
                        }
                    }
                }
            }
        }
    }

    fun cancel(id: String) {
        prefs.edit().remove(id).commit()
        alarms.cancel(broadcast(id, FIRE))
        notifications.cancel(id, 1)
        notifications.cancel(id, 2)
    }

    fun fire(id: String) {
        val deadline = entries()[id] ?: return
        cancel(id)
        if (notifications.areNotificationsEnabled()) post(id, deadline, true)
    }

    @SuppressLint("MissingPermission") // Callers check areNotificationsEnabled(), including runtime denial.
    private fun post(id: String, deadline: ClockDeadline, ringing: Boolean) {
        val stop = broadcast(id, CANCEL)
        val label = deadline.label(ZoneId.systemDefault())
        val notice = Notification.Builder(context, if (ringing) RING else PENDING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentTitle(if (ringing) "¡Hora! $label" else label)
            .setOngoing(!ringing)
            .setShowWhen(false)
            .addAction(Notification.Action.Builder(null, if (ringing) "Detener" else "Cancelar", stop).build())
        if (ringing) notice.setTimeoutAfter(60_000)
        notifications.notify(id, if (ringing) 2 else 1, notice.build().apply {
            if (ringing) flags = flags or Notification.FLAG_INSISTENT
        })
    }
}

@Composable
internal fun ClockSettings(enabled: Boolean) {
    val context = LocalContext.current
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    val store = remember(context) { ClockStore(context) }
    var exact by remember { mutableStateOf(false) }
    var audible by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(store.entries()) }
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    DisposableEffect(context, store, lifecycle) {
        val zoneReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                zone = ZoneId.systemDefault()
            }
        }
        ContextCompat.registerReceiver(context, zoneReceiver, IntentFilter(Intent.ACTION_TIMEZONE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            active = store.entries()
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exact = store.alarms.canScheduleExactAlarms()
                audible = store.channelsEnabled()
                active = store.entries()
                zone = ZoneId.systemDefault()
            }
        }
        lifecycle?.addObserver(observer)
        store.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            context.unregisterReceiver(zoneReceiver)
            lifecycle?.removeObserver(observer)
            store.prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure {
            android.widget.Toast.makeText(context, "Abre los ajustes de Pana.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    if (!enabled && active.isEmpty()) return
    if (active.isNotEmpty()) Text("Avisos pendientes de Pana · ${active.size}. Cambiar de reloj no los traslada ni los cancela.")
    if (!exact) {
        TextButton(onClick = {
            open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
        }) { Text("Permitir alarmas exactas") }
    }
    if (!audible) {
        TextButton(onClick = {
            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }) { Text("Activar notificaciones y sonido de alarmas") }
    }
    if (exact && audible) Text("Reloj de Pana disponible")
    active.toList().sortedBy { it.second.wall }.forEach { (id, deadline) ->
        TextButton(onClick = { BackgroundClock.receive(context, operation(context, CANCEL, id)) }) {
            Text("Cancelar · ${deadline.label(zone)}")
        }
    }
}
