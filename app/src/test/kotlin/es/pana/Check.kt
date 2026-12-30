package es.pana

import es.pana.Command.Kind.*

fun main() {
    var checks = 0
    fun check(ok: Boolean) {
        kotlin.check(ok) { "Caso ${checks + 1}" }
        checks++
    }
    fun read(text: String) = Command.parse(text)
    check(read("Pon un temporizador de diez minutos").number == 600)
    check(read("temporizador de una hora").number == 3600)
    check(read("temporizador de treinta y cinco segundos").number == 35)
    for ((text, seconds) in mapOf(
        "Avísame en treinta segundos" to 30,
        "Avísame en un minuto" to 60,
        "Avísame en 15 minutos." to 900,
        "Avisame en una hora" to 3600,
        "Avísame en 24 horas" to 86400,
        "Avísame en media hora" to 1800,
        "Avísame en un cuarto de hora" to 900,
        "Pon un temporizador de media hora" to 1800,
        "Temporizador para un cuarto de hora" to 900,
    )) {
        check(read(text) == Command(TIMER, number = seconds))
    }
    check(read("alarma a las 07:30").number == 450)
    check(read("pon una alarma a las siete y media").number == 450)
    check(read("alarma a la una y cuarto").number == 75)
    check(read("alarma a las veintidós").number == 1320)
    fun alarm(text: String, minutes: Int, alternative: Int? = null) {
        check(read(text) == Command(ALARM, number = minutes, alternative = alternative))
    }
    alarm("alarma a las 6", 360, 1080)
    alarm("alarma a las 6:00", 360)
    alarm("pon una alarma para las seis de la tarde", 1080)
    alarm("despiértame a las siete y media de la mañana", 450)
    alarm("despiértame a las diez menos cuarto", 585, 1305)
    alarm("alarma a las doce", 720, 0)
    alarm("alarma a la una y cuarto de la madrugada", 75)
    alarm("alarma a las diez y veinte de la noche", 1340)
    alarm("alarma a las doce menos cuarto de la noche", 1425)
    alarm("despiértame a las doce del mediodía", 720)
    alarm("despiértame al mediodía", 720)
    alarm("alarma para medianoche", 0)
    alarm("alarma a las dieciocho treinta", 1110)
    alarm("alarma a las veintitrés cincuenta y nueve", 1439)
    alarm("hola pana despiértame a las seis y treinta y cinco", 395, 1115)
    alarm("¡Avísame a las siete!", 420, 1140)
    alarm("Avísame a la una", 60, 780)
    alarm("Avísame a las siete menos cuarto de la tarde", 1125)
    alarm("Avísame a las 18:30", 1110)
    alarm("Avísame a medianoche", 0)
    alarm("Avísame al mediodía", 720)
    for (bad in listOf("Avísame", "Avísame en", "Avísame en cinco", "Avísame en cero minutos",
        "Avísame en 25 horas", "Avísame a las 25:00", "Avísame cuando llegue", "Avísame mañana",
        "Avísame en cinco minutos y llama a mamá", "Avísame a las siete para salir")) {
        check(read(bad) == Command.INVALID)
    }
    for (bad in listOf("24", "10:", "10:5", "10:media", "10:000", "18 de la tarde",
        "cero de la mañana", "dos de la noche", "once de la madrugada", "diez menos sesenta", "diez menos cero", "diez y",
        "diez y sesenta", "diez de la noche y media", "diez mañana", "diez y media y abre vídeos")) {
        check(read("alarma a las $bad") == Command.INVALID)
    }
    check(read("¿Qué tiempo hace?").kind == WEATHER)
    check(read("previsión para las próximas horas") == Command(WEATHER))
    check(read("¿Qué tiempo hace en París?") == Command(WEATHER, "parís"))
    check(Command.parse("hola pana tiempo en buenos aires", true) == Command(WEATHER, "buenos aires"))
    check(read("va a llover en Lima en las próximas horas").value == "lima")
    check(read("previsión para las próximas horas en Berlín").value == "berlín")
    check(read("tiempo en A&count=2") == Command.INVALID)
    check(read("abre NewPipe").value == "org.schabi.newpipe")
    check(read("abre metro list").value == "com.metrolist.music")
    check(read("llama a mamá por whats app").channel == "whatsapp")
    check(read("llamar a papá por telegram").value == "papa")
    check(read("llama a mamá").channel == "telefono")
    check(Command.parse("hola pana abre vídeos", true).kind == APP)
    check(Command.parse("abre vídeos", true) == Command.INVALID)
    for (bad in listOf("", "llama al 112", "llama a mamá por signal", "abre ajustes", "temporizador de cero segundos",
        "temporizador de 25 horas", "alarma a las 24:00", "alarma a las 10:60", "abre música y llama a pedro", "no llames a mamá"))
        check(read(bad) == Command.INVALID)
    for (s in listOf("llama a ana", "abre música", "temporizador de un minuto", "alarma a las ocho", "tiempo")) {
        val c = read(s)
        check(c.permitted(false, true, false))
        check(c.permitted(false, false, true) == (c.kind == WEATHER))
        check(!c.permitted(false, false, false))
        check(!c.permitted(true, false, false))
        check(c.permitted(true, true, true) == (c.kind == WEATHER))
        check(c.permitted(true, false, true) == (c.kind == WEATHER))
    }
    check(read("temporizador de 24 horas").number == 86400)
    check(read("alarma a las 00:00").kind == ALARM)
    check(read("alarma a las 23:59").number == 1439)
    check(!Command.INVALID.permitted(false, true, true))
    check(Command.parse("hola pana", true) == Command.INVALID)
    val favorite = Favorite("Mamá", "+34 612345678", " test_user ").normalized()
    check(favorite == Favorite("mama", "+34612345678", "test_user"))
    check(favorite.valid())
    check(favorite.matches(read("llama a mamá por whatsapp")))
    check(!favorite.matches(read("llama a papá")))
    check(!favorite.copy(user = "").matches(read("llama a mamá por telegram")))
    check(!favorite.copy(phone = "").matches(read("llama a mamá")))
    check(!favorite.copy(phone = "123").valid())
    check(!favorite.copy(user = "@test").valid())
    check(!favorite.copy(alias = "").valid())
    check(Favorite("", "", "").valid())
    val session = VoiceSession(true, 120000)
    check(session.accept("abre música", false, 0) == null && session.waiting)
    check(session.accept("hola", false, 10) == null && session.waiting)
    check(session.accept("hola para", true, 20) == null && session.waiting)
    check(session.accept("hola pana", false, 119999) == null && !session.waiting)
    check(session.deadline == 131999L)
    check(session.accept("", false, 120000) == null)
    check(session.accept("tiempo en París", false, 120100) == read("tiempo en París"))
    check(session.accept("abre música", false, 131999) == Command.INVALID)
    val constrained = VoiceSession(true, 1000)
    check(constrained.accept("hola", true, 1) == null && !constrained.waiting)
    check(constrained.accept("abre vídeos", false, 2) == read("abre vídeos"))
    check(VoiceSession(true, 1000).accept("hola pana abre vídeos", false, 5) == read("abre vídeos"))
    check(VoiceSession(true, 1000).accept("hola tiempo en París", true, 5) == read("tiempo en París"))
    check(VoiceSession(false, 1000).accept("abre música", false, 2) == read("abre música"))
    val alert = "avísame a las siete"
    val timer = "avísame en cinco minutos"
    check(VoiceSession(false, 1000).accept(alert, false, 2) == read(alert))
    check(VoiceSession(true, 1000).accept("Hola, Pana. $timer", false, 2) == read(timer))
    val afterGreeting = VoiceSession(true, 1000)
    check(afterGreeting.accept("hola pana", false, 2) == null && !afterGreeting.waiting)
    check(afterGreeting.accept(alert, false, 3) == read(alert))
    val ana = PhoneMatch("Ana María", "+34612345678")
    check(ana.matches("ana"))
    check(ana.matches("ana maria"))
    check(!ana.copy(name = "Mariana").matches("ana"))
    check(!ana.copy(number = "*123#").matches("ana"))
    check(ana.copy(number = "612345678").matches("ana"))
    println("$checks comprobaciones correctas")
}
