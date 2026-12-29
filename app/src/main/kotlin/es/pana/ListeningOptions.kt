package es.pana

import android.content.Context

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

internal fun storedClockConsent(native: Boolean, voice: Boolean, locked: Boolean) =
    ClockConsent(voice = voice && !native, locked = voice && !native && locked)

internal data class ListeningOptions(
    val minutes: Int = 2,
    val repeat: Boolean = false,
    val microphone: MicrophonePolicy = MicrophonePolicy.PHONE,
    val weather: Boolean = false,
    val feedback: Boolean = false,
    val voiceClock: Boolean = false,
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
    val clockConsent get() = ClockConsent(voiceClock, voiceClock && lockedClock)

    fun withVoiceClock(enabled: Boolean) =
        if (voiceClock == enabled) this else copy(voiceClock = enabled, lockedClock = false)

    fun forStart(automatic: Boolean) =
        if (automatic) copy(minutes = 0, repeat = true, microphone = headsetMicrophone) else this

    val duration get() = if (minutes == 0) "Sin límite" else "$minutes min"

    fun save(context: Context) = synchronized(Companion) {
        preferences(context).edit().putInt("minutes", minutes).putBoolean("repeat", repeat)
            .putString("microphone", microphone.name)
            .putBoolean("bt", microphone == MicrophonePolicy.BLUETOOTH).putBoolean("weather", weather)
            .putBoolean("feedback", feedback).remove("nativeClock").putBoolean("lockedClock", clockConsent.locked)
            .putBoolean("lowPower", lowPower).putBoolean("voiceClock", clockConsent.voice)
            .putBoolean("autoHeadset", autoHeadset)
            .putString("headsetMicrophone", headsetMicrophone.name).putBoolean("pausePlayback", pausePlayback)
            .putBoolean("voiceCalls", voiceCalls).putBoolean("lockedCalls", callConsent.locked)
            .putBoolean("resumeAfterCall", callConsent.locked && resumeAfterCall).apply()
    }

    companion object {
        private fun preferences(context: Context) = context.getSharedPreferences("listening", Context.MODE_PRIVATE)

        @Synchronized
        fun load(context: Context) = with(preferences(context)) {
            val clock = storedClockConsent(
                getBoolean("nativeClock", false), getBoolean("voiceClock", false), getBoolean("lockedClock", false),
            )
            if (contains("nativeClock")) {
                edit().putBoolean("voiceClock", clock.voice).putBoolean("lockedClock", clock.locked)
                    .remove("nativeClock").apply()
            }
            ListeningOptions(
                getInt("minutes", 2).takeIf { it in listOf(0, 2, 15, 60) } ?: 2,
                getBoolean("repeat", false),
                storedMicrophone(getString("microphone", null),
                    if (getBoolean("bt", false)) MicrophonePolicy.BLUETOOTH else MicrophonePolicy.PHONE),
                getBoolean("weather", false), getBoolean("feedback", false),
                clock.voice, clock.locked, getBoolean("lowPower", false),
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
