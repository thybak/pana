package es.pana

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

internal enum class SettingsPage(val title: String) {
    INDEX("Ajustes"),
    ACTIVATION("Activación"),
    POWER("Botón de encendido"),
    HEADSET("Gesto de auriculares"),
    WAKE("«Hola Pana»"),
    AUDIO("Audio y auriculares"),
    SPEECH("Voz y respuestas"),
    CLOCK("Alarmas y temporizadores"),
    CALLS("Llamadas y contactos"),
    PRIVACY("Privacidad y permisos"),
    ADVANCED("Avanzado");

    val parent get() = when (this) {
        INDEX -> null
        POWER, HEADSET, WAKE -> ACTIVATION
        else -> INDEX
    }
}

@Composable
internal fun SettingsScreen(
    page: SettingsPage,
    open: (SettingsPage) -> Unit,
    options: ListeningOptions,
    change: (ListeningOptions) -> Unit,
    active: Boolean,
    contacts: @Composable () -> Unit,
) {
    when (page) {
        SettingsPage.INDEX -> {
            SettingsLink(SettingsPage.ACTIVATION, "Asistente digital, botones y saludo", open)
            SettingsLink(SettingsPage.AUDIO, options.microphone.title, open)
            SettingsLink(SettingsPage.SPEECH,
                if (options.feedback) "Respuestas por voz activadas" else "Voz local y señales sonoras", open)
            SettingsLink(SettingsPage.CLOCK, options.provider.title, open)
            SettingsLink(SettingsPage.CALLS, "Confirmación por voz, agenda y alias", open)
            SettingsLink(SettingsPage.PRIVACY, "Micrófono, notificaciones y tiempo en segundo plano", open)
            SettingsLink(SettingsPage.ADVANCED, "Consumo y reconocimiento del saludo", open)
        }
        SettingsPage.ACTIVATION -> {
            AssistantSettings()
            Text("Activar con un botón", style = MaterialTheme.typography.titleMedium)
            SettingsLink(SettingsPage.POWER, "Pulsación larga · se configura en Android", open)
            SettingsLink(SettingsPage.HEADSET, "Corta o larga según el accesorio", open)
            Text("Activación por voz", style = MaterialTheme.typography.titleMedium)
            SettingsLink(SettingsPage.WAKE, options.duration, open)
            Option("Activar «Hola Pana» al conectar auriculares de llamadas", options.autoHeadset) {
                change(options.copy(autoHeadset = it))
            }
            if (options.autoHeadset) {
                Text("La espera dura hasta que desconectes los auriculares o detengas la sesión.")
                TextButton({ open(SettingsPage.AUDIO) }) { Text("Cambiar micrófono de los auriculares") }
            }
        }
        SettingsPage.POWER, SettingsPage.HEADSET -> ButtonSettings(page, active)
        SettingsPage.WAKE -> WakeSettings(options, change)
        SettingsPage.AUDIO -> AudioSettings(options, change)
        SettingsPage.SPEECH -> {
            Option("Leer respuestas, errores y confirmaciones por voz", options.feedback) {
                change(options.copy(feedback = it))
            }
            Text("Sin voz, dos pitidos indican envío sin confirmar. Tres indican confirmación del reloj.")
            SpeechSettings(enabled = !active)
        }
        SettingsPage.CLOCK -> ClockOptions(options, change, active)
        SettingsPage.CALLS -> {
            Option("Permitir llamadas con confirmación por voz en segundo plano", options.voiceCalls) {
                change(options.copy(voiceCalls = it, lockedCalls = false, resumeAfterCall = false))
            }
            if (options.voiceCalls) {
                Option("Permitir llamadas también con el móvil bloqueado", options.lockedCalls) {
                    change(options.copy(lockedCalls = it, resumeAfterCall = false))
                }
                if (options.lockedCalls) {
                    Option("Reanudar «Hola Pana» después de las llamadas", options.resumeAfterCall) {
                        change(options.copy(resumeAfterCall = it))
                    }
                    Text("En sesiones con repetición, recupera la escucha tras terminar o cancelar una llamada si Android comunica su final. Requiere acceso al estado del teléfono.")
                }
                Text("Pana puede pronunciar el nombre del contacto. Cualquier voz o grabación podría dar la orden y confirmarla. Los permisos nuevos se aplican al iniciar otra sesión.")
            }
            HorizontalDivider()
            contacts()
        }
        SettingsPage.PRIVACY -> {
            VoicePermissionSettings()
            HorizontalDivider()
            Option("Permitir y leer el tiempo en segundo plano o con bloqueo", options.weather) {
                change(options.copy(weather = it))
            }
            Text("Cualquier voz que llegue al micrófono puede consultar el tiempo. La respuesta puede salir por el altavoz.")
        }
        SettingsPage.ADVANCED -> {
            Option("Usar un solo reconocedor durante la espera", options.lowPower) {
                change(options.copy(lowPower = it))
            }
            Text("Reduce el procesamiento de audio, pero puede costar más detectar el saludo.")
        }
    }
}

@Composable
private fun SettingsLink(page: SettingsPage, summary: String, open: (SettingsPage) -> Unit) {
    ListItem(
        headlineContent = { Text(page.title) },
        supportingContent = { Text(summary) },
        trailingContent = { Text("›", style = MaterialTheme.typography.titleLarge) },
        modifier = Modifier.clickable(role = Role.Button) { open(page) },
    )
}

@Composable
private fun WakeSettings(options: ListeningOptions, change: (ListeningOptions) -> Unit) {
    Text("Duración de la próxima sesión con «Hola Pana»")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (value in listOf(2, 15, 60, 0)) {
            val next = options.copy(minutes = value)
            FilterChip(options.minutes == value, { change(next) }, { Text(next.duration) })
        }
    }
    Option("Volver a esperar «Hola Pana» tras cada orden", options.repeat) {
        change(options.copy(repeat = it))
    }
    Text("La espera mantiene el micrófono activo y consume batería. Detén la sesión desde el inicio o la notificación.")
}

@Composable
private fun AudioSettings(options: ListeningOptions, change: (ListeningOptions) -> Unit) {
    Text("Micrófono al iniciar la escucha manualmente", style = MaterialTheme.typography.titleMedium)
    MicrophoneChoices(options.microphone) { change(options.copy(microphone = it)) }
    if (options.autoHeadset) {
        Text("Micrófono al conectar auriculares", style = MaterialTheme.typography.titleMedium)
        MicrophoneChoices(options.headsetMicrophone) { change(options.copy(headsetMicrophone = it)) }
        Text("Si aparece una notificación de inicio, tócala. Como asistente, Pana puede empezar incluso con bloqueo.")
    }
    Text("Teléfono e Híbrido usan el micrófono del móvil para esperar «Hola Pana» y conservan la calidad de la música. Si llevas el móvil guardado, puede costar más detectar el saludo. Híbrido cambia a los auriculares tras un saludo separado. Bluetooth usa los auriculares también durante la espera y puede reducir la calidad de la música.")
    Text("En una orden directa desde la app, el dispositivo o los auriculares, Híbrido usa el micrófono Bluetooth si hay auriculares de llamadas y el del móvil si no los hay. Híbrido y Bluetooth necesitan el permiso de Dispositivos cercanos.")
    Option("Pausar la reproducción al activar Pana", options.pausePlayback) {
        change(options.copy(pausePlayback = it))
    }
    Text("Pana solicita una pausa al reconocer «Hola Pana» o al iniciar la escucha directa desde la app, el dispositivo o los auriculares. La mantiene hasta terminar de responder, incluidas las confirmaciones. La pausa y la reanudación dependen del reproductor.")
}

@Composable
private fun ClockOptions(options: ListeningOptions, change: (ListeningOptions) -> Unit, active: Boolean) {
    Text("Con Pana visible y el móvil desbloqueado se usa Reloj. En segundo plano elige una opción.")
    Column(Modifier.selectableGroup()) {
        for (provider in ClockProvider.entries) {
            if (provider == ClockProvider.INTERNAL && !ACCEPT_NEW_INTERNAL_ALERTS) continue
            val selected = provider == options.provider
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(selected, role = Role.RadioButton) { change(options.select(provider)) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
}

@Composable
private fun MicrophoneChoices(selected: MicrophonePolicy, change: (MicrophonePolicy) -> Unit) {
    Column(Modifier.selectableGroup()) {
        for (policy in MicrophonePolicy.entries) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(selected == policy, role = Role.RadioButton) { change(policy) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected == policy, onClick = null)
                Text(policy.title, Modifier.padding(start = 12.dp))
            }
        }
    }
}

@Composable
private fun Option(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = change)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Text(label)
    }
}
