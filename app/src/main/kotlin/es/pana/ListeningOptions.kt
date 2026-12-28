package es.pana

import android.content.Context

// The internal provider remains available. Never gate recovery, ringing or cancellation.
internal const val ACCEPT_NEW_INTERNAL_ALERTS = true

internal enum class ClockProvider(val title: String) {
    REVIEW("Revisar cada orden"),
    EXTERNAL("Enviar por voz a Reloj (experimental)"),
    INTERNAL("Usar el reloj de Pana"),
}

internal enum class MicrophonePolicy(val title: String) {
    PHONE("Teléfono"),
    BLUETOOTH("Auriculares Bluetooth"),
    HYBRID("Híbrido (experimental)");

    val needsBluetoothPermission get() = this != PHONE

    fun forSession(wake: Boolean, headsetAvailable: Boolean): MicrophonePolicy = when {
        this != HYBRID || wake -> this
        headsetAvailable -> BLUETOOTH
        else -> PHONE
    }
}

internal fun storedMicrophone(value: String?, fallback: MicrophonePolicy) =
    MicrophonePolicy.entries.firstOrNull { it.name == value } ?: fallback

// Keep the existing on-disk keys for rollback. Conflicting flags never authorize a provider.
internal fun storedProvider(native: Boolean, voice: Boolean, acceptInternal: Boolean = ACCEPT_NEW_INTERNAL_ALERTS) = when {
    native == voice -> ClockProvider.REVIEW
    voice -> ClockProvider.EXTERNAL
    acceptInternal -> ClockProvider.INTERNAL
    else -> ClockProvider.REVIEW
}

internal data class ListeningOptions(
    val minutes: Int = 2,
    val repeat: Boolean = false,
    val microphone: MicrophonePolicy = MicrophonePolicy.PHONE,
    val weather: Boolean = false,
    val feedback: Boolean = false,
    val provider: ClockProvider = ClockProvider.REVIEW,
    val lockedClock: Boolean = false,
    val lowPower: Boolean = false,
    val autoHeadset: Boolean = false,
    val voiceCalls: Boolean = false,
    val lockedCalls: Boolean = false,
    val headsetMicrophone: MicrophonePolicy = MicrophonePolicy.BLUETOOTH,
    val pausePlayback: Boolean = false,
    val resumeAfterCall: Boolean = false,
) {
    val callConsent get() = CallConsent(voiceCalls, voiceCalls && lockedCalls)
    val clockConsent get() = ClockConsent(provider == ClockProvider.INTERNAL,
        provider == ClockProvider.EXTERNAL, provider != ClockProvider.REVIEW && lockedClock)

    fun select(next: ClockProvider) = if (provider == next) this else copy(provider = next, lockedClock = false)

    fun forStart(automatic: Boolean) =
        if (automatic) copy(minutes = 0, repeat = true, microphone = headsetMicrophone) else this

    val duration get() = if (minutes == 0) "Sin límite" else "$minutes min"

    fun save(context: Context) {
        preferences(context).edit().putInt("minutes", minutes).putBoolean("repeat", repeat)
            .putString("microphone", microphone.name)
            .putBoolean("bt", microphone == MicrophonePolicy.BLUETOOTH).putBoolean("weather", weather)
            .putBoolean("feedback", feedback).putBoolean("nativeClock", clockConsent.native).putBoolean("lockedClock", clockConsent.locked)
            .putBoolean("lowPower", lowPower).putBoolean("voiceClock", clockConsent.voice)
            .putBoolean("autoHeadset", autoHeadset)
            .putString("headsetMicrophone", headsetMicrophone.name).putBoolean("pausePlayback", pausePlayback)
            .putBoolean("voiceCalls", voiceCalls).putBoolean("lockedCalls", callConsent.locked)
            .putBoolean("resumeAfterCall", callConsent.locked && resumeAfterCall).apply()
    }

    companion object {
        private fun preferences(context: Context) = context.getSharedPreferences("listening", Context.MODE_PRIVATE)

        fun load(context: Context) = with(preferences(context)) {
            val provider = storedProvider(getBoolean("nativeClock", false), getBoolean("voiceClock", false))
            ListeningOptions(
                getInt("minutes", 2).takeIf { it in listOf(0, 2, 15, 60) } ?: 2,
                getBoolean("repeat", false),
                storedMicrophone(getString("microphone", null),
                    if (getBoolean("bt", false)) MicrophonePolicy.BLUETOOTH else MicrophonePolicy.PHONE),
                getBoolean("weather", false), getBoolean("feedback", false),
                provider, provider != ClockProvider.REVIEW && getBoolean("lockedClock", false), getBoolean("lowPower", false),
                getBoolean("autoHeadset", false),
                voiceCalls = getBoolean("voiceCalls", false),
                lockedCalls = getBoolean("voiceCalls", false) && getBoolean("lockedCalls", false),
                headsetMicrophone = storedMicrophone(getString("headsetMicrophone", null), MicrophonePolicy.BLUETOOTH),
                pausePlayback = getBoolean("pausePlayback", false),
                resumeAfterCall = getBoolean("resumeAfterCall", false),
            )
        }
    }
}
