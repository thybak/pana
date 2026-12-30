package es.pana

import org.junit.Assert.*
import org.junit.Test

class PolicyTest {
    private val voice = ClockConsent(voice = true, locked = true)
    private val clocks = listOf(
        Command.parse("temporizador de un minuto"), Command.parse("alarma a las 18:30"),
        Command(Command.Kind.ALARM, number = 0), Command(Command.Kind.ALARM, number = 1439),
        Command(Command.Kind.TIMER, number = 1), Command(Command.Kind.TIMER, number = 86400),
    )

    @Test fun backgroundClockRequiresConsentForTheCurrentLockState() {
        for (command in clocks) {
            for (locked in listOf(false, true)) {
                fun route(clock: ClockConsent) = command.route(locked, false, false, clock)
                assertEquals(Route.VOICE_CLOCK, route(voice))
                assertEquals(Route.REVIEW, route(ClockConsent(locked = true)))
                assertEquals(Route.REVIEW, route(ClockConsent()))
                assertEquals(if (locked) Route.REVIEW else Route.VOICE_CLOCK, route(voice.copy(locked = false)))
            }
        }
    }

    @Test fun foregroundRequiresAnInteractiveUnlockedDevice() {
        for (command in clocks) {
            for (clock in listOf(voice, ClockConsent())) {
                assertEquals(Route.VISIBLE, command.route(false, true, false, clock))
                assertEquals(Route.REVIEW, command.route(true, true, false, clock.copy(locked = false)))
            }
            assertEquals(Route.VOICE_CLOCK, command.route(true, true, false, voice))
        }
    }

    @Test fun invalidDataNeverReachesReviewOrScheduling() {
        for (command in listOf(
            Command.INVALID, Command(Command.Kind.TIMER, number = 0), Command(Command.Kind.TIMER, number = 86401),
            Command(Command.Kind.ALARM, number = -1), Command(Command.Kind.ALARM, number = 1440),
            Command(Command.Kind.ALARM, number = 60, alternative = 1440),
            Command(Command.Kind.TIMER, number = 30, alternative = 60),
        )) {
            for (clock in listOf(ClockConsent(), voice)) {
                assertEquals(Route.REJECT, command.route(false, true, true, clock))
                assertEquals(Route.REJECT, command.route(false, false, true, clock))
                assertEquals(Route.REJECT, command.route(true, false, true, clock))
            }
        }
    }

    @Test fun settingsChangesCanOnlyRestrictSessionConsent() {
        assertEquals(voice, voice.restrictTo(voice))
        assertEquals(ClockConsent(), ClockConsent().restrictTo(voice))
        assertEquals(ClockConsent(), voice.restrictTo(ClockConsent()))
        val unlocked = voice.copy(locked = false)
        assertEquals(unlocked, unlocked.restrictTo(voice))
        assertEquals(unlocked, voice.restrictTo(unlocked))
    }

    @Test fun otherSensitiveActionsStillRequireUserGesture() {
        for (clock in listOf(ClockConsent(), voice)) {
            for (text in listOf("llama a ana", "abre música")) {
                val command = Command.parse(text)
                assertEquals(Route.VISIBLE, command.route(false, true, true, clock))
                assertEquals(Route.REVIEW, command.route(false, false, true, clock))
                assertEquals(Route.REVIEW, command.route(true, true, true, clock))
            }
            val weather = Command.parse("tiempo en Madrid")
            assertEquals(Route.WEATHER, weather.route(false, true, false, clock))
            assertEquals(Route.REJECT, weather.route(true, true, false, clock))
            assertEquals(Route.WEATHER, weather.route(true, false, true, clock))
        }
    }

    @Test fun ambiguousAlarmCanBeClarifiedByVoiceOnlyWithConsent() {
        val command = Command.parse("alarma a las seis")
        assertEquals(Route.VISIBLE, command.route(false, true, false, voice))
        for (locked in listOf(true, false)) {
            assertEquals(Route.VOICE_CLOCK, command.route(locked, false, false, voice))
            assertEquals(Route.REVIEW, command.route(locked, false, false))
        }
        assertEquals(Route.REVIEW, command.route(true, false, false, voice.copy(locked = false)))
    }

    @Test fun notificationDescribesTheActionWithoutContactDetails() {
        assertEquals("abrir el marcador", Command.parse("llama a ana").reviewAction())
        assertEquals("revisar el chat", Command.parse("llama a ana por WhatsApp").reviewAction())
        assertEquals("elegir la hora", Command.parse("alarma a las seis").reviewAction())
        assertEquals("enviar la alarma de las 18:30 a Reloj", Command.parse("alarma a las 18:30").reviewAction())
        assertEquals("enviar el temporizador de 60 s a Reloj", Command.parse("temporizador de un minuto").reviewAction())
    }

    @Test fun voiceCallsRequireTheirOwnPermissionAndLockConsent() {
        val full = CallConsent(enabled = true, locked = true)
        val phone = Command.parse("llama a ana")
        for (locked in listOf(false, true)) {
            assertEquals(Route.VOICE_CALL, phone.route(locked, false, false, calls = full, canCall = true))
            assertEquals(Route.REVIEW, phone.route(locked, false, false, calls = full))
            assertEquals(Route.REVIEW, phone.route(locked, false, false, canCall = true))
            for (channel in listOf("WhatsApp", "Telegram")) {
                assertEquals(Route.REVIEW, Command.parse("llama a ana por $channel")
                    .route(locked, false, false, calls = full, canCall = true))
            }
        }
        assertEquals(Route.VISIBLE, phone.route(false, true, false, calls = full, canCall = true))
        val unlocked = full.copy(locked = false)
        assertEquals(Route.REVIEW, phone.route(true, false, false, calls = unlocked, canCall = true))
        assertEquals(unlocked, unlocked.restrictTo(full))
        assertEquals(unlocked, full.restrictTo(unlocked))
        assertEquals(CallConsent(), full.restrictTo(CallConsent()))
    }

    @Test fun reviewPromptsDoNotAnnounceContactsOrClaimCompletion() {
        assertEquals("Desbloquea el móvil y toca la notificación para confirmar el contacto.",
            Command.parse("llama a ana").reviewPrompt(true))
        assertEquals("Toca la notificación para elegir la hora.", Command.parse("alarma a las seis").reviewPrompt(false))
        assertEquals("Toca la notificación para enviar el temporizador a Reloj.",
            Command.parse("temporizador de un minuto").reviewPrompt(false))
    }

    @Test fun repeatedTurnsRunOneDecoderAndRequireNewGreeting() {
        assertTrue(ListeningSession(true, true, 0, 0).useKeywordDecoder)
        val session = ListeningSession(true, true, 0, 0, lowPower = true)
        assertFalse(session.useKeywordDecoder)
        repeat(3) {
            val turn = session.turn()
            assertNull(turn.accept("abre música", false, 101))
            assertNull(turn.accept("hola pana", false, 102))
            assertEquals(Command.parse("abre música"), turn.accept("abre música", false, 103))
            assertTrue(session.anotherTurn(104))
        }
    }
}
