package es.pana

import android.os.SystemClock
import kotlinx.coroutines.delay
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
    onActivate: () -> Unit,
    onStop: () -> Unit,
    onText: (String) -> Unit,
    onSource: () -> Unit,
) {
    // Keep unsaved contact details and session permissions out of saved instance state.
    var contact by remember { mutableStateOf(initial) }
    var text by remember { mutableStateOf("") }
    var settings by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val page = settings
    BackHandler(enabled = page != null) { settings = page?.parent }
    val output = voice.output
    val active = voice.active
    MaterialTheme(colorScheme = darkColorScheme(
        primary = colorResource(R.color.pana_accent),
        surface = colorResource(R.color.pana_surface),
    )) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 20.dp)) {
                if (page == null) {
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
                        TextButton({ settings = SettingsPage.INDEX }, Modifier.align(Alignment.CenterVertically)) {
                            Text("Ajustes")
                        }
                    }
                } else {
                    TextButton({ settings = page.parent }) {
                        Text(if (page == SettingsPage.INDEX) "Volver al inicio" else "Atrás")
                    }
                    Text(page.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                }
                if (active) {
                    Text(voice.phase, color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleLarge)
                    Countdown(voice.deadline)
                    if (voice.waitingForWake && page == null) {
                        OutlinedButton(onActivate, Modifier.fillMaxWidth()) { Text("Escuchar una orden") }
                    }
                    Button(onStop, Modifier.fillMaxWidth()) { Text("Detener sesión") }
                }
                key(page) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (page != null) {
                            SettingsScreen(page, { settings = it }, options, change, active) {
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
                            }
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
                                    else "Para oír el tiempo en segundo plano, activa su lectura en Privacidad y permisos.")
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
internal fun Countdown(deadline: Long) {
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
private fun Field(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
}
