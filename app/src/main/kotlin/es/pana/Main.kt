package es.pana

import android.Manifest
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun Context.blocked() =
    getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false ||
        getSystemService(PowerManager::class.java)?.isInteractive != true

class Main : ComponentActivity() {
    private val visible get() = Sessions.foreground.current
    private val prefs by lazy { getSharedPreferences("private", MODE_PRIVATE) }
    private var options by mutableStateOf(ListeningOptions())
    private var operation: Job? = null
    private var output = ""
        set(value) {
            field = value
            Voice.output = value
        }
    private var pending: (() -> Unit)? = null
    private var ready = false
    private var permissionDone: CompletableDeferred<Unit>? = null
    private var dialog: AlertDialog? = null
    private var dismissed: CompletableDeferred<Unit>? = null
    private var settingsMessage by mutableStateOf("")
    private var contactsAllowed by mutableStateOf(false)
    private fun granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.isEmpty() || result.values.any { !it }) {
            pending = null
            permissionDone?.complete(Unit)
            output = "Permiso denegado. Puedes concederlo en Ajustes de Android → Pana → Permisos."
            if (Manifest.permission.READ_CONTACTS in result || Manifest.permission.CALL_PHONE in result ||
                Manifest.permission.READ_PHONE_STATE in result
            ) {
                settingsMessage = output
            }
        } else {
            ready = true
            resumeAction()
        }
    }

    private fun resumeAction() {
        contactsAllowed = granted(Manifest.permission.READ_CONTACTS)
        if (options.voiceCalls && !granted(Manifest.permission.CALL_PHONE)) {
            options = options.copy(voiceCalls = false, lockedCalls = false, resumeAfterCall = false)
            options.save(this)
        }
        if (options.resumeAfterCall && !granted(Manifest.permission.READ_PHONE_STATE)) {
            options = options.copy(resumeAfterCall = false)
            options.save(this)
        }
        if (!ready || visible !== this) return
        ready = false
        val action = pending
        pending = null
        if (!blocked()) action?.invoke()
        permissionDone?.complete(Unit)
    }

    private fun requestContacts(action: () -> Unit) {
        permissionDone = CompletableDeferred()
        pending = action
        permissions.launch(arrayOf(Manifest.permission.READ_CONTACTS))
    }

    override fun onResume() {
        super.onResume()
        Sessions.foreground.resume(this)
        resumeAction()
        acceptReview()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (visible === this) acceptReview()
    }

    private fun acceptReview() {
        val action = intent.action ?: return
        if (!action.startsWith("es.pana.REVIEW.")) return
        intent.action = null
        Review.accept(action, this)
    }

    override fun onDestroy() {
        permissionDone?.cancel()
        dialog?.dismiss()
        super.onDestroy()
    }

    override fun onPause() {
        Sessions.foreground.pause(this)
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.filterTouchesWhenObscured = true
        options = ListeningOptions.load(this)
        val initial = readFavorite()
        setContent {
            PanaScreen(
                Voice.state.collectAsState().value, initial, options, ::changeOptions, ::listen, ::save, contactsAllowed, settingsMessage,
                onContacts = { requestContacts { settingsMessage = "" } },
                onActivate = {
                    if (visible === this && !blocked() && granted(Manifest.permission.RECORD_AUDIO)) {
                        Sessions.audio.owner?.activateWake()
                    }
                },
                onStop = {
                    stopService(Intent(this, Listen::class.java))
                    output = "Sesión detenida"
                },
                onText = { execute(Command.parse(it)) },
                onSource = { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/"))) }
            )
        }
    }

    private fun save(input: Favorite) {
        if (blocked() || visible !== this) return
        val contact = input.normalized()
        if (!contact.valid()) {
            settingsMessage = "Revisa el alias, el número o el usuario."
            return
        }
        prefs.edit().putString("alias", contact.alias).putString("phone", contact.phone)
            .putString("user", contact.user).apply()
        settingsMessage = if (contact.alias.isEmpty()) "Alias borrado." else "Alias guardado."
    }

    private fun changeOptions(next: ListeningOptions) {
        if (blocked() || visible !== this) return
        if (next.voiceCalls && !granted(Manifest.permission.CALL_PHONE)) {
            pending = {
                changeOptions(options.copy(voiceCalls = true, lockedCalls = false, resumeAfterCall = false))
                settingsMessage = ""
            }
            permissions.launch(arrayOf(Manifest.permission.CALL_PHONE))
            return
        }
        if (next.resumeAfterCall && !granted(Manifest.permission.READ_PHONE_STATE)) {
            pending = {
                if (options.callConsent.locked) changeOptions(options.copy(resumeAfterCall = true))
                settingsMessage = ""
            }
            permissions.launch(arrayOf(Manifest.permission.READ_PHONE_STATE))
            return
        }
        if (next.autoHeadset && !options.autoHeadset) {
            val missing = buildList {
                add(Manifest.permission.RECORD_AUDIO)
                add(Manifest.permission.BLUETOOTH_CONNECT)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.filterNot(::granted)
            if (missing.isNotEmpty()) {
                pending = { changeOptions(next) }
                permissions.launch(missing.toTypedArray())
                return
            }
        }
        if (!next.autoHeadset && options.autoHeadset) {
            HeadsetReceiver.dismiss(this)
            if (Sessions.audio.owner?.automatic == true) stopService(Intent(this, Listen::class.java))
        }
        options = next
        next.save(this)
    }

    private fun listen(wake: Boolean) {
        if (blocked() || visible !== this) return
        val missing = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (options.microphone.needsBluetoothPermission) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (wake && Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            pending = { listen(wake) }
            permissions.launch(missing.toTypedArray())
            return
        }
        val notifications = checkNotNull(getSystemService(android.app.NotificationManager::class.java))
        if (wake && (!notifications.areNotificationsEnabled() ||
                notifications.getNotificationChannel("mic")?.importance == android.app.NotificationManager.IMPORTANCE_NONE)
        ) {
            output = "Activa las notificaciones de Pana en Android para controlar la escucha."
            return
        }
        operation?.cancel()
        try {
            startForegroundService(Intent(this, Listen::class.java)
                .putExtra("wake", wake))
        } catch (_: RuntimeException) {
            output = "No se pudo iniciar el micrófono."
        }
    }

    private fun open(intent: Intent?, success: String = "Se ha abierto la aplicación de destino."): Boolean {
        if (blocked() || visible !== this) return false
        try {
            startActivity(requireNotNull(intent))
            output = success
            return true
        } catch (_: RuntimeException) {
            output = "No hay una aplicación compatible disponible."
            return false
        }
    }

    // Keep the microphone closed through permission, lookup and nested confirmation dialogs.
    internal suspend fun executeTurn(command: Command, feedback: Boolean): TurnOutcome {
        var sent = false
        try {
            val finished = withTimeoutOrNull(90_000) {
                execute(command) { sent = true }
                while (!isDestroyed) {
                    val permission = permissionDone
                    val lookup = operation
                    val closed = dismissed
                    when {
                        permission?.isActive == true -> permission.join()
                        lookup?.isActive == true -> lookup.join()
                        closed?.isActive == true -> closed.join()
                        else -> break
                    }
                }
                true
            }
            if (finished == null) output = "Se agotó el tiempo de confirmación."
            return when {
                command.isClock && sent -> TurnOutcome("Solicitud enviada a Reloj.", Cue.SENT)
                command.isClock -> TurnOutcome("No se envió la solicitud a Reloj.", Cue.ERROR)
                else -> TurnOutcome(output, read = feedback && command.kind != Command.Kind.CALL &&
                    visible === this && !blocked())
            }
        } finally {
            pending = null
            permissionDone?.cancel()
            operation?.cancel()
            dialog?.dismiss()
        }
    }

    private fun execute(command: Command, clockSent: () -> Unit = {}) {
        if (!command.permitted(blocked(), visible === this, false)) {
            output = "Orden desconocida o bloqueada."
            return
        }
        operation?.cancel()
        command.alternative?.let { other ->
            val choices = listOf(command.number, other).sorted()
            output = "Elige la hora de la alarma."
            AlertDialog.Builder(this).setTitle("¿A qué hora?")
                .setItems(choices.map { it.clockLabel() }.toTypedArray()) { _, index ->
                    execute(command.copy(number = choices[index], alternative = null), clockSent)
                }
                .setNegativeButton("Cancelar", null).create().showPrivate()
            return
        }
        when (command.kind) {
            Command.Kind.TIMER, Command.Kind.ALARM -> {
                if (open(destination(command), "Solicitud enviada a Reloj.")) clockSent()
            }
            Command.Kind.APP -> open(destination(command))
            Command.Kind.CALL -> call(command)
            Command.Kind.WEATHER -> operation = lifecycleScope.launch {
                output = "Consultando…"
                output = withContext(Dispatchers.IO) { Weather.forecast(command.value) }
            }
            Command.Kind.INVALID -> output = "Orden no disponible"
        }
    }

    private fun call(command: Command) {
        val favorite = readFavorite()
        if (favorite.matches(command)) {
            openContact(command, favorite)
            return
        }
        if (command.channel == "telegram") {
            output = "Guarda el usuario de Telegram en Ajustes → Alias."
            return
        }
        if (!granted(Manifest.permission.READ_CONTACTS)) {
            requestContacts { execute(command) }
            return
        }
        operation = lifecycleScope.launch {
            output = "Buscando en la agenda…"
            val matches = ContactResolver(this@Main).agenda(command.value)
            if (matches == null) {
                output = "No se pudo leer la agenda. Revisa el permiso de contactos."
                return@launch
            }
            if (blocked() || visible !== this@Main) {
                output = "Búsqueda cancelada."
                return@launch
            }
            fun choose(match: PhoneMatch) {
                if (blocked() || visible !== this@Main) return
                if (command.channel == "whatsapp" && !match.number.matches(Regex("\\+[1-9][0-9]{6,14}"))) {
                    output = "WhatsApp necesita un número con prefijo internacional (+)."
                    return
                }
                openContact(command, Favorite(match.name, match.number, ""))
            }
            when (matches.size) {
                0 -> output = "No hay teléfonos para ese nombre. Prueba con el nombre de la agenda."
                1 -> choose(matches.first())
                else -> {
                    output = "Elige un número."
                    AlertDialog.Builder(this@Main).setTitle("¿A quién quieres llamar?")
                        .setItems(matches.map { "${it.name} · ${it.number}" }.toTypedArray()) { _, i -> choose(matches[i]) }
                        .setNegativeButton("Cancelar", null).create().showPrivate()
                }
            }
        }
    }

    private fun openContact(command: Command, contact: Favorite) {
        val intent = when (command.channel) {
            "telegram" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/${contact.user}"))
                .setPackage("org.telegram.messenger")
            "whatsapp" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${contact.phone.drop(1)}"))
                .setPackage("com.whatsapp")
            "telefono" -> {
                open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", contact.phone, null)), "Comprueba el número y pulsa Llamar.")
                return
            }
            else -> return
        }
        output = "Confirma el destino del chat."
        val dialog = AlertDialog.Builder(this)
            .setTitle("¿Abrir ${command.channel} para ${contact.alias}?")
            .setMessage("${if (command.channel == "telegram") "@${contact.user}" else contact.phone}\nCompleta la llamada en la aplicación de destino.")
            .setPositiveButton("Abrir") { _, _ -> open(intent) }
            .setNegativeButton("Cancelar", null).create()
        dialog.showPrivate()
    }

    private fun AlertDialog.showPrivate() {
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window?.decorView?.filterTouchesWhenObscured = true
        val done = CompletableDeferred<Unit>()
        dialog = this
        dismissed = done
        setOnDismissListener {
            if (dialog === this) dialog = null
            done.complete(Unit)
        }
        show()
    }
}
