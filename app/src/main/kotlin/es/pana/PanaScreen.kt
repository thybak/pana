package es.pana

import android.os.SystemClock
import kotlinx.coroutines.delay
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun PanaScreen(
    voice: VoiceState,
    initial: Favorite,
    options: ListeningOptions,
    change: (ListeningOptions) -> Unit,
    onListen: (Boolean) -> Unit,
    onSave: (Favorite) -> Unit,
    contactsAllowed: Boolean,
    settingsMessage: String,
    onContacts: () -> Unit,
    onStop: () -> Unit,
    onText: (String) -> Unit,
    onSource: () -> Unit,
) {
    // Keep unsaved contact details and session permissions out of saved instance state.
    var contact by remember { mutableStateOf(initial) }
    var text by remember { mutableStateOf("") }
    var settings by remember { mutableStateOf(false) }
    val output = voice.output
    val active = voice.active
    MaterialTheme(colorScheme = darkColorScheme(
        primary = colorResource(R.color.pana_accent),
        surface = colorResource(R.color.pana_surface),
    )) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 20.dp)) {
                FlowRow(Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(Modifier.align(Alignment.CenterVertically),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painterResource(R.drawable.pana_logo),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                        )
                        Text("Pana", style = MaterialTheme.typography.headlineLarge)
                    }
                    TextButton({ settings = !settings }, Modifier.align(Alignment.CenterVertically)) {
                        Text(if (settings) "Volver al inicio" else "Ajustes")
                    }
                }
                if (active) {
                    Text(voice.phase, color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleLarge)
                    Countdown(voice.deadline)
                    Button(onStop, Modifier.fillMaxWidth()) { Text("Detener sesión") }
                }
                key(settings) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (settings) {
                            AssistantSettings()
                            Text("Escucha", style = MaterialTheme.typography.titleLarge)
                            Text("Duración de la próxima sesión con «Hola Pana»")
                            for (row in listOf(listOf(2, 15), listOf(60, 0))) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    for (value in row) {
                                        val next = options.copy(minutes = value)
                                        FilterChip(options.minutes == value, { change(next) }, { Text(next.duration) })
                                    }
                                }
                            }
                            Option("Volver a esperar «Hola Pana» tras cada orden", options.repeat) {
                                change(options.copy(repeat = it))
                            }
                            Text("La espera mantiene el micrófono activo y consume batería. Detén la sesión desde el inicio o la notificación.")
                            Option("Usar un solo reconocedor durante la espera", options.lowPower) {
                                change(options.copy(lowPower = it))
                            }
                            Text("Reduce el procesamiento de audio, pero puede costar más detectar el saludo.")
                            Option("Exigir micrófono Bluetooth", options.bluetooth) { change(options.copy(bluetooth = it)) }
                            Option("Activar «Hola Pana» al conectar auriculares de llamadas", options.autoHeadset) {
                                change(options.copy(autoHeadset = it))
                            }
                            Text("Con Pana visible empieza automáticamente. Como asistente puede empezar incluso con bloqueo. Si aparece una notificación de inicio, tócala. Usa el micrófono Bluetooth sin límite hasta desconectar o detener la sesión.")
                            Option("Permitir y leer el tiempo en segundo plano o con bloqueo", options.weather) {
                                change(options.copy(weather = it))
                            }
                            Option("Leer respuestas, errores y confirmaciones por voz", options.feedback) { change(options.copy(feedback = it)) }
                            Text("Sin voz, dos pitidos indican envío sin confirmar. Tres indican confirmación del reloj.")
                            Text("Cualquiera que se oiga podrá consultar el tiempo. La respuesta puede salir por el altavoz.")
                            HorizontalDivider()
                            Text("Alarmas y temporizadores", style = MaterialTheme.typography.titleLarge)
                            Text("Con Pana visible y el móvil desbloqueado se usa Reloj. En segundo plano elige una opción.")
                            Column(Modifier.selectableGroup()) {
                                for (provider in ClockProvider.entries) {
                                    if (provider == ClockProvider.INTERNAL && !ACCEPT_NEW_INTERNAL_ALERTS) continue
                                    val selected = provider == options.provider
                                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        .selectable(selected, role = Role.RadioButton) { change(options.select(provider)) },
                                        verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(selected, onClick = null)
                                        Text(provider.title, Modifier.padding(start = 12.dp))
                                    }
                                }
                            }
                            if (options.provider != ClockProvider.REVIEW) {
                                Text("Cualquier voz podría crear avisos durante la escucha.")
                                Option("Permitir también con la pantalla bloqueada", options.lockedClock) {
                                    change(options.copy(lockedClock = it))
                                }
                            }
                            if (options.provider == ClockProvider.EXTERNAL && !active) ClockDiagnostics()
                            Text("Si hace falta revisar la orden, desbloquea y toca la notificación en 60 segundos.")
                            ClockSettings(options.provider == ClockProvider.INTERNAL)
                            HorizontalDivider()
                            SpeechSettings(enabled = !active)
                            HorizontalDivider()
                            Text("Llamadas telefónicas", style = MaterialTheme.typography.titleLarge)
                            Option("Permitir llamadas con confirmación por voz en segundo plano", options.voiceCalls) {
                                change(options.copy(voiceCalls = it, lockedCalls = false))
                            }
                            if (options.voiceCalls) {
                                Option("Permitir llamadas también con el móvil bloqueado", options.lockedCalls) {
                                    change(options.copy(lockedCalls = it))
                                }
                                Text("Pana puede pronunciar el nombre del contacto. Cualquier voz o grabación podría dar la orden y confirmarla. Los permisos nuevos se aplican al iniciar otra sesión.")
                            }
                            HorizontalDivider()
                            Text("Agenda", style = MaterialTheme.typography.titleLarge)
                            Text("Pana busca por nombre al pedir una llamada o WhatsApp. No guarda una copia de la agenda.")
                            if (contactsAllowed) Text("Acceso concedido") else if (!active) {
                                OutlinedButton(onContacts) { Text("Permitir leer contactos") }
                            }
                            Text("Alias opcional", style = MaterialTheme.typography.titleMedium)
                            Text("Tiene prioridad sobre la agenda. Para borrarlo, vacía los campos y guarda.")
                            Field("Alias, por ejemplo mamá", contact.alias) { contact = contact.copy(alias = it) }
                            Field("Teléfono internacional con +", contact.phone) { contact = contact.copy(phone = it) }
                            Field("Usuario de Telegram sin @", contact.user) { contact = contact.copy(user = it) }
                            Button({ onSave(contact) }) { Text("Guardar alias") }
                            if (settingsMessage.isNotEmpty()) Text(settingsMessage)
                        } else {
                            if (!active) {
                                Text("Micrófono inactivo", color = MaterialTheme.colorScheme.primary)
                                Button({ onListen(false) }, Modifier.fillMaxWidth()) {
                                    Text("Escuchar una orden · 12 s")
                                }
                                Text("Tras la señal, di tu orden directamente. Por ejemplo, «abre música».")
                                OutlinedButton({ onListen(true) }, Modifier.fillMaxWidth()) {
                                    Text("Esperar «Hola Pana» · ${options.duration}")
                                }
                                Text("Di «Hola Pana», espera la doble señal y di tu orden. " +
                                    if (options.repeat) "Después volveré a esperar el saludo." else "La sesión termina tras una orden.")
                                Text(if (options.weather) "El tiempo se leerá también en segundo plano."
                                    else "Para oír el tiempo en segundo plano, activa su lectura en Ajustes.")
                            }
                            if (output.isNotEmpty()) {
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(16.dp)) {
                                        Text("Respuesta", color = MaterialTheme.colorScheme.primary)
                                        Text(output, style = MaterialTheme.typography.bodyLarge)
                                    }
                                }
                            }
                            if (!active) {
                                HorizontalDivider()
                                Field("Escribe una orden", text) { text = it }
                                Button({ onText(text) }, enabled = text.isNotBlank()) { Text("Ejecutar texto") }
                            }
                            TextButton(onSource) { Text("Tiempo · Open-Meteo (CC BY 4.0)") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Countdown(deadline: Long) {
    if (deadline == 0L) return
    val left by produceState(0L, deadline) {
        do {
            value = (deadline - SystemClock.elapsedRealtime() + 999).coerceAtLeast(0) / 1000
            delay(1000)
        } while (value > 0)
    }
    Text("Tiempo restante · ${left / 60}:${(left % 60).toString().padStart(2, '0')}")
}

@Composable
private fun Option(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = change)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Text(label)
    }
}

@Composable
private fun Field(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
}
