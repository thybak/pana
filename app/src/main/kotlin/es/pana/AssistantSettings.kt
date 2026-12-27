package es.pana

import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun AssistantSettings() {
    val context = LocalContext.current
    var active by remember { mutableStateOf(context.assistantActive()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        active = context.assistantActive()
    }
    Text(if (active) "Pana es tu asistente. Al invocarlo, escucha una orden durante 12 segundos."
        else "Para invocar a Pana con el gesto de Android, elige Pana como asistente. Concede antes micrófono y notificaciones.")
    var showHelp by remember { mutableStateOf(false) }
    OutlinedButton({
        showHelp = true
        for (action in listOf(Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) {
            try {
                launcher.launch(Intent(action))
                break
            } catch (_: android.content.ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
    }) { Text("Elegir asistente de Android") }
    if (showHelp && !active) {
        Text("Si no aparece el selector, busca «asistente digital» en Ajustes de Android → Aplicaciones predeterminadas.")
    }
}

@Composable
internal fun ClockDiagnostics() {
    val context = LocalContext.current
    val lifecycle = androidx.compose.ui.platform.LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    var issues by remember { mutableStateOf(emptyList<String>()) }
    DisposableEffect(context, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                issues = buildList {
                    if (!context.assistantActive()) add("Pulsa «Elegir asistente de Android» y selecciona Pana.")
                    if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) add("Concede acceso al micrófono en Ajustes de Android → Pana → Permisos.")
                    val notices = context.getSystemService(android.app.NotificationManager::class.java)
                    if (notices?.areNotificationsEnabled() != true ||
                        notices.getNotificationChannel("mic")?.importance == android.app.NotificationManager.IMPORTANCE_NONE
                    ) add("Activa las notificaciones de Pana y el canal «Sesión de voz» en Android.")
                    for ((kind, name) in listOf(Command.Kind.ALARM to "alarmas", Command.Kind.TIMER to "temporizadores")) {
                        if (context.voiceClockIntent(Command(kind, number = 60)) == null) {
                            add("No hay Reloj compatible por voz para $name. Instala uno compatible o elige revisar cada orden.")
                        }
                    }
                }
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    for (issue in issues) Text(issue)
}
