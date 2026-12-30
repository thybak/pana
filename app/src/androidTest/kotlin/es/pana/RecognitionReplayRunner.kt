package es.pana

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import java.io.File
import org.json.JSONObject

/** Replays local fixtures against the packaged native engine without starting any Pana activity or service. */
class RecognitionReplayRunner : Instrumentation() {
    private var realtime = false
    private var lowPower = false

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        realtime = arguments?.getString("realtime") == "true"
        lowPower = arguments?.getString("lowPower") == "true"
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            result.putString("stream", "\n${runCorpus()}\n")
            finish(Activity.RESULT_OK, result)
        } catch (failure: Exception) {
            result.putString("stream", "\nReplay failed: ${failure.javaClass.simpleName}\n")
            finish(Activity.RESULT_CANCELED, result)
        } catch (failure: LinkageError) {
            result.putString("stream", "\nReplay could not load its native library\n")
            finish(Activity.RESULT_CANCELED, result)
        }
    }

    private fun runCorpus(): String {
        val directory = File(targetContext.filesDir, "pana-replay")
        val corpus = JSONObject(File(directory, "corpus.json").readText())
        val cases = corpus.getJSONArray("cases")
        require(cases.length() > 0)
        val contacts = corpus.optJSONObject("contacts") ?: JSONObject()
        val pssBefore = Debug.getPss()
        val started = SystemClock.elapsedRealtime()
        return createSpeechEngine(targetContext).use { engine ->
            val loadMs = SystemClock.elapsedRealtime() - started
            val pssLoaded = Debug.getPss()
            val scores = (0 until cases.length()).map { index ->
                val fixture = cases.getJSONObject(index)
                val name = fixture.getString("pcm")
                require(name.matches(Regex("[a-zA-Z0-9_-]+\\.pcm")))
                replay(engine, File(directory, name), fixture, contacts)
            }
            val pssAfter = Debug.getPss()
            buildString {
                appendLine("realtime=$realtime lowPower=$lowPower load_ms=$loadMs pss_before_kib=$pssBefore " +
                    "pss_loaded_kib=$pssLoaded pss_after_kib=$pssAfter")
                scores.forEachIndexed { index, score ->
                    appendLine("case=${index + 1} mode=${score.mode} correct=${score.correct} " +
                        "wakes=${score.wakes} audio_ms=${score.audioMs} latency_ms=${score.latencyMs ?: "-"}")
                }
                for (mode in scores.map { it.mode }.distinct()) {
                    val subset = scores.filter { it.mode == mode }
                    appendLine("$mode correct=${subset.count { it.correct }}/${subset.size}")
                }
                val actions = scores.filter { it.mode == "direct" || it.mode == "wake" && it.expected != "wake" }
                appendLine("actions_correct=${actions.count { it.correct }}/${actions.size}")
                appendLine("missed_wakes=${scores.count { it.mode == "wake" && it.wakes == 0 }}")
                appendLine("false_wakes=${scores.filter { it.mode == "negative" }.sumOf { it.wakes }}")
                val ambient = scores.filter { it.mode == "ambient" }
                val ambientMs = ambient.sumOf { it.audioMs }
                if (ambientMs > 0) {
                    appendLine("ambient_false_wakes=${ambient.sumOf { it.wakes }} ambient_ms=$ambientMs " +
                        "false_wakes_per_hour=${ambient.sumOf { it.wakes } * 3_600_000.0 / ambientMs}")
                }
                appendLine("false_confirmations=${scores.count { it.mode == "confirm" && it.expected == "reject" && !it.correct }}")
                if (realtime) {
                    val latencies = scores.filter { it.correct }.mapNotNull { it.latencyMs }.sorted()
                    if (latencies.isNotEmpty()) {
                        appendLine("latency_ms n=${latencies.size} p50=${percentile(latencies, 0.50)} " +
                            "p95=${percentile(latencies, 0.95)}")
                    }
                }
            }
        }
    }

    private fun replay(engine: RecognitionEngine, pcm: File, fixture: JSONObject, contacts: JSONObject): Score {
        val mode = fixture.getString("mode")
        require(mode in setOf("direct", "wake", "negative", "ambient", "confirm"))
        val wake = mode in setOf("wake", "negative", "ambient")
        val expected = fixture.getString("expected")
        val speechEnd = fixture.optLong("speechEndMs", -1)
        val budget = ListeningSession(wake, repeat = mode == "ambient", minutes = 0, start = 0, lowPower = lowPower)
        var turn = budget.turn()
        val confirmation = CallConfirmation(0, Long.MAX_VALUE)
        var outcome = if (mode == "confirm") "reject" else "none"
        var decided = false
        var wakes = 0
        var audioMs = 0L
        var latencyMs: Long? = null
        val stream = if (mode == "confirm") engine.openBinaryReplyStream()
        else engine.openStream(withWakeDetection = budget.useKeywordDecoder)
        stream.use {
            pcm.inputStream().buffered().use { input ->
                val started = SystemClock.elapsedRealtime()
                stream.replayPcm(input, awaitingWake = { turn.waiting }, beforeChunk = { samples ->
                    audioMs = samples * 1000 / RECOGNITION_SAMPLE_RATE
                    if (realtime) {
                        val wait = started + audioMs - SystemClock.elapsedRealtime()
                        if (wait > 0) SystemClock.sleep(wait)
                    }
                }) { result ->
                    val now = if (realtime) SystemClock.elapsedRealtime() - started else audioMs
                    if (!decided) {
                        if (mode == "confirm" && result.text.isNotBlank()) {
                            if (confirmation.accept(result.text, now)) outcome = "accept"
                            decided = true
                        } else if (mode != "confirm") {
                            val waiting = turn.waiting
                            val command = turn.accept(result.text, result.wakeMatched, now)
                            if (waiting && (!turn.waiting || command != null)) {
                                wakes++
                                outcome = "wake"
                            }
                            if (mode == "ambient" || mode == "negative") {
                                if (wakes > 0) turn = budget.turn()
                            } else if (command != null) {
                                outcome = action(command, contacts)
                                decided = true
                            } else if (expected == "wake" && outcome == "wake") decided = true
                        }
                        if (decided && realtime && speechEnd >= 0 && now >= speechEnd) {
                            latencyMs = now - speechEnd
                        }
                    }
                }
            }
        }
        return Score(mode, expected, outcome == expected, wakes, audioMs, latencyMs)
    }

    private fun action(command: Command, contacts: JSONObject): String = when (command.kind) {
        Command.Kind.ALARM -> "ALARM:${command.number}:${command.alternative ?: "-"}"
        Command.Kind.TIMER -> "TIMER:${command.number}"
        Command.Kind.CALL -> {
            val matches = contacts.keys().asSequence().filter { PhoneMatch(it, "").matchesName(command.value) }.toList()
            val contact = matches.singleOrNull()?.let { contacts.getString(it) } ?: "-"
            "CALL:${command.channel}:$contact"
        }
        Command.Kind.WEATHER -> "WEATHER:${command.value}"
        Command.Kind.APP -> "APP:${command.value}"
        Command.Kind.INVALID -> "invalid"
    }

    private fun percentile(sorted: List<Long>, fraction: Double) =
        sorted[kotlin.math.ceil(sorted.size * fraction).toInt() - 1]

    private data class Score(
        val mode: String,
        val expected: String,
        val correct: Boolean,
        val wakes: Int,
        val audioMs: Long,
        val latencyMs: Long?,
    )
}
