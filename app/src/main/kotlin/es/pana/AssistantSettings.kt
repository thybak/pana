package es.pana

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import kotlinx.coroutines.delay

@Composable
internal fun AssistantSettings() {
    val context = LocalContext.current
    val active = onResumeValue(context::assistantActive)
    val microphone = onResumeValue(context::hasAssistantMicrophone)
    val notifications = onResumeValue(context::hasVoiceNotifications)
    Text("Asistente digital", style = MaterialTheme.typography.titleMedium)
    Text(if (active) "Pana es tu asistente. Al invocarlo, espera la señal y di una orden sin saludo."
        else "Elige Pana como asistente digital para usar los gestos compatibles.")
    if (active && (!microphone || !notifications)) {
        Text("Antes de escuchar una orden, revisa el micrófono y las notificaciones en Privacidad y permisos.")
    }
    ChooseAssistantButton()
    if (!active) Text("Si no aparece el selector, busca «asistente digital» en los ajustes de Android.")
}

@Composable
private fun ChooseAssistantButton() = AndroidSettingsButton(
    "Elegir asistente de Android",
    Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
    Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
    Intent(Settings.ACTION_SETTINGS),
)

@Composable
internal fun ButtonSettings(page: SettingsPage, listening: Boolean) {
    val context = LocalContext.current
    val active = onResumeValue(context::assistantActive)
    if (page == SettingsPage.POWER) {
        Text("En Pixel, abre Sistema → Gestos → Mantener pulsado el botón de encendido y elige «Asistente digital». En otros móviles, busca «botón de encendido» o «botón lateral».")
        Text("Android decide qué gestos ofrece y cuánto debes mantener el botón. La pulsación corta sigue controlando la pantalla.")
        AndroidSettingsButton("Abrir ajustes de Android", Intent(Settings.ACTION_SETTINGS))
    } else {
        Text("En la app o los ajustes del fabricante, asigna «Asistente de voz» a uno de los gestos disponibles. Según el modelo, puede ser una pulsación corta, larga u otro gesto.")
        Text("En los Shokz OpenFit 2+, activa la función de asistente en la app Shokz y mantén pulsada la zona táctil. El botón físico se usa para música, volumen y llamadas.")
        Text("Si Android pregunta qué app debe atender la orden de voz, elige Pana. El gesto y la ruta de audio dependen del accesorio y de Android.")
    }
    if (!active) {
        Text("Antes de probar, vuelve a Activación y elige Pana como asistente digital.")
    }
    ActivationTest(active, listening)
}

@Composable
private fun ActivationTest(active: Boolean, listening: Boolean) {
    val context = LocalContext.current
    val check = Sessions.activationCheck
    val state = check.state.collectAsState().value
    var error by remember { mutableStateOf("") }
    DisposableEffect(check) {
        onDispose { check.clear() }
    }
    val waiting = state as? ActivationCheck.State.Waiting
    LaunchedEffect(waiting) {
        if (waiting != null) {
            delay((waiting.deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            check.expire(waiting)
        }
    }
    Text("La prueba comprueba si llega una solicitud del asistente, sin activar el micrófono. Prueba un solo control cada vez.")
    OutlinedButton({
        val service = Sessions.assistant
        error = when {
            !context.assistantActive() || service == null -> "Pana no está disponible como asistente. Revisa su selección en Activación."
            Sessions.audio.owner != null || service.pending != null -> "Termina la sesión actual antes de probar."
            else -> {
                check.start()
                ""
            }
        }
    }, enabled = active && !listening) { Text("Probar activación") }
    if (listening) Text("Detén la sesión antes de probar la activación.")
    if (error.isNotEmpty()) Text(error)
    if (state == ActivationCheck.State.Idle) return

    AlertDialog(
        onDismissRequest = check::clear,
        title = { Text(when (state) {
            ActivationCheck.State.Received -> "Activación recibida"
            ActivationCheck.State.Expired -> "No llegó ninguna activación"
            else -> "Esperando activación"
        }) },
        text = {
            when (state) {
                ActivationCheck.State.Received -> Text("Pana recibió una solicitud del asistente. Puedes cerrar la prueba e invocarlo de nuevo para hablar.")
                ActivationCheck.State.Expired -> Text("Revisa el gesto en Android o en los ajustes del fabricante y vuelve a probar.")
                is ActivationCheck.State.Waiting -> Column {
                    Text("Acciona ahora el control que quieres comprobar.")
                    Countdown(state.deadline)
                }
                ActivationCheck.State.Idle -> Unit
            }
        },
        confirmButton = {
            TextButton(check::clear) { Text(if (waiting != null) "Cancelar" else "Cerrar") }
        },
    )
}

@Composable
internal fun VoicePermissionSettings() {
    val context = LocalContext.current
    val microphone = onResumeValue(context::hasAssistantMicrophone)
    val notifications = onResumeValue(context::hasVoiceNotifications)
    Text(if (microphone) "Micrófono permitido" else "Permite el micrófono para escuchar órdenes.")
    AndroidSettingsButton(
        "Permisos de Pana",
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )
    Text(if (notifications) "Notificaciones de sesión activadas"
        else "Activa las notificaciones de Pana y el canal «Sesión de voz» para controlar la escucha.")
    AndroidSettingsButton(
        "Notificaciones de Pana",
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
    )
}

@Composable
private fun AndroidSettingsButton(label: String, vararg intents: Intent) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    OutlinedButton({
        failed = intents.none { context.tryOpenSettings(it) }
    }) { Text(label) }
    if (failed) Text("No se pudo abrir esta pantalla. Busca la opción en Ajustes de Android.")
}

private fun Context.tryOpenSettings(intent: Intent) = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

@Composable
private fun <T> onResumeValue(read: () -> T): T {
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    val readCurrent by rememberUpdatedState(read)
    var value by remember { mutableStateOf(read()) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) value = readCurrent()
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    return value
}

@Composable
internal fun ClockDiagnostics() {
    val context = LocalContext.current
    val assistantIssue = onResumeValue { assistantClockIssue(context) }
    val issues = onResumeValue {
        buildList {
            if (!context.hasAssistantMicrophone()) add("Concede el micrófono en Privacidad y permisos.")
            if (!context.hasVoiceNotifications()) add("Activa el canal «Sesión de voz» en Privacidad y permisos.")
            for ((kind, name) in listOf(Command.Kind.ALARM to "alarmas", Command.Kind.TIMER to "temporizadores")) {
                if (context.voiceClockTarget(Command(kind)) == null) {
                    add("No hay Reloj compatible por voz para $name. Instala uno compatible o elige revisar cada orden.")
                }
            }
        }
    }
    if (assistantIssue != null) {
        Text(assistantIssue.trim())
        ChooseAssistantButton()
    }
    for (issue in issues) Text(issue)
}
