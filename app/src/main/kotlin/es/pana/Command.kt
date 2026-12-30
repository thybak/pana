package es.pana

import java.text.Normalizer

internal data class Command(
    val kind: Kind,
    val value: String = "",
    val channel: String = "",
    val number: Int = 0,
    // Second possible minute of day for a 12-hour alarm without a day period.
    val alternative: Int? = null,
) {
    enum class Kind { INVALID, WEATHER, TIMER, ALARM, APP, CALL }

    companion object {
        val INVALID = Command(Kind.INVALID)
        private const val PREFIX = "hola pana "
        private val punctuatedGreeting = Regex("^hola,? pana(?=$|[ ,.:!?])", RegexOption.IGNORE_CASE)
        private val marks = Regex("\\p{M}")
        private val punctuation = Regex("[¿?¡!,.]+$|^[¿¡]+")
        private val spaces = Regex("\\s+")
        private val digits = Regex("[0-9]{1,4}")
        private val numbers = buildMap {
            val small = ("cero uno dos tres cuatro cinco seis siete ocho nueve diez once doce trece " +
                "catorce quince dieciseis diecisiete dieciocho diecinueve veinte").split(' ')
            small.forEachIndexed { index, word -> put(word, index) }
            put("un", 1)
            put("una", 1)
            listOf("veinti", "treinta", "cuarenta", "cincuenta", "sesenta").forEachIndexed { i, word ->
                val base = 20 + i * 10
                if (i > 0) put(word, base)
                val prefix = if (i == 0) word else "$word y "
                for (j in 1..9) put(prefix + small[j], base + j)
            }
        }
        private const val HOURS = "(?: (?:en |para )?las pr[oó]ximas horas)?"
        private val weather = Regex(
            "(?:el tiempo|tiempo|qu[eé] tiempo (?:hace|va a hacer)|previsi[oó]n|va a llover)" +
                HOURS + "(?: en ([\\p{L}]+(?:[ '’-][\\p{L}]+)*?))?" + HOURS
        )
        private val app = Regex("(?:abre|abrir) (?:metro ?list|metro lista|musica|new ?pipe|videos)")
        private val call = Regex("(?:llama|llamar) a ([a-z ]+?)(?: por (telegram|whatsapp|whats app|telefono))?")
        private val imperative = Regex("^(?:pon|crea|programa) (?:una? )?")
        private val timer = Regex("temporizador (?:de |para )?(.+)")
        private val duration = Regex("(.+) (segundo|minuto|hora)s?")
        private val alarm = Regex("(?:alarma|despiertame) (.+)")
        private val relativeAlert = Regex("avisame en (.+)")
        private val absoluteAlert = Regex("avisame (al? .+)")

        fun clean(raw: String) = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
            .replace(marks, "").replace(punctuation, "").trim { it <= ' ' }.replace(spaces, " ")

        // Strip punctuation at the exact wake phrase boundary, without rewriting the command.
        internal fun wakeInput(raw: String): String {
            val phrase = raw.trim().replace(spaces, " ")
            val greeting = punctuatedGreeting.find(phrase) ?: return phrase
            val suffix = phrase.substring(greeting.range.last + 1).trimStart()
            if (suffix.startsWith("..")) return phrase
            return PREFIX + suffix.dropWhile { it in " ,.:!?¿¡" }
        }

        fun parseNumber(s: String) = if (digits.matches(s)) s.toInt() else numbers[s] ?: -1

        private fun parseTimer(text: String): Command {
            val seconds = when (text) {
                "media hora" -> 1800
                "un cuarto de hora" -> 900
                else -> {
                    val (amount, unit) = duration.matchEntire(text)?.destructured ?: return INVALID
                    parseNumber(amount) * when (unit) {
                        "hora" -> 3600
                        "minuto" -> 60
                        else -> 1
                    }
                }
            }
            return if (seconds in 1..86400) Command(Kind.TIMER, number = seconds) else INVALID
        }

        fun parse(raw: String, wake: Boolean = false): Command {
            // Preserve accents in place names sent to the geocoder.
            val phrase = Normalizer.normalize(raw.trim().lowercase(), Normalizer.Form.NFC)
                .replace(punctuation, "").trim().replace(spaces, " ")
            val normalized = clean(phrase)
            if (wake && !normalized.startsWith(PREFIX)) return INVALID
            val text = normalized.removePrefix(PREFIX)
            weather.matchEntire(phrase.removePrefix(PREFIX))?.let {
                return Command(Kind.WEATHER, it.groupValues[1])
            }
            if (app.matches(text)) {
                val video = text.endsWith("pipe") || text.endsWith("videos")
                return Command(Kind.APP, if (video) "org.schabi.newpipe" else "com.metrolist.music")
            }
            call.matchEntire(text)?.let {
                val (name, channel) = it.destructured
                if (" por " in name) return INVALID
                return Command(Kind.CALL, name, channel.ifEmpty { "telefono" }.replace(" ", ""))
            }
            val request = imperative.replaceFirst(text, "")
            (timer.matchEntire(request) ?: relativeAlert.matchEntire(text))?.let {
                return parseTimer(it.groupValues[1])
            }
            (alarm.matchEntire(request) ?: absoluteAlert.matchEntire(text))?.let {
                return SpanishTimeParser.parse(it.groupValues[1])
            }
            return INVALID
        }
    }
}
