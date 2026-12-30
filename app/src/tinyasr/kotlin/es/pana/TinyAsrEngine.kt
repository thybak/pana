package es.pana

import android.content.Context
import androidx.annotation.Keep
import java.io.File

internal fun createSpeechEngine(context: Context): RecognitionEngine = TinyAsrEngine(context)

internal class TinyAsrEngine(context: Context) : RecognitionEngine {
    private var model = loadModel(context)

    override fun openStream(withWakeDetection: Boolean): RecognitionStream {
        check(model != 0L)
        // TinyASR supplies no independent wake evidence. VoiceSession matches the final text.
        return TinyAsrStream(TinyAsrNative.open(model))
    }

    override fun openBinaryReplyStream(): RecognitionStream {
        check(model != 0L)
        return TinyAsrStream(TinyAsrNative.open(model), binaryReply = true)
    }

    override fun close() {
        TinyAsrNative.closeModel(model)
        model = 0
    }

    private class TinyAsrStream(private var session: Long, binaryReply: Boolean = false) : RecognitionStream {
        private val events = TinyAsrEvents(binaryReply)

        override fun accept(samples: ShortArray, count: Int, awaitingWake: Boolean): List<FinalUtterance> {
            check(session != 0L)
            require(count in 0..samples.size)
            if (count == 0) return emptyList()
            return buildList {
                var offset = 0
                while (offset < count) {
                    val length = minOf(count - offset, RECOGNITION_SAMPLE_RATE / 10)
                    val json = TinyAsrNative.push(session, samples, offset, length).decodeToString()
                    events.accept(json) { add(it) }
                    offset += length
                }
            }
        }

        override fun close() {
            // Closing is a discard. A forced finish can emit text from an incomplete turn.
            TinyAsrNative.closeStream(session)
            session = 0
        }
    }

    private companion object {
        // Serialized in-process; each file becomes visible only after a complete extraction.
        @Synchronized
        fun loadModel(context: Context): Long {
            val assets = context.assets
            val revision = assets.open("tinyasr/revision").bufferedReader().use { it.readText().trim() }
            val directory = File(context.cacheDir, "tinyasr/$revision")
            check(directory.mkdirs() || directory.isDirectory)
            fun path(name: String): ByteArray {
                val destination = File(directory, name)
                if (!destination.isFile) {
                    val temporary = File.createTempFile(name, ".part", directory)
                    try {
                        assets.open("tinyasr/$name").use { input ->
                            temporary.outputStream().use { input.copyTo(it) }
                        }
                        check(temporary.renameTo(destination))
                    } finally {
                        temporary.delete()
                    }
                }
                return (destination.absolutePath + '\u0000').encodeToByteArray()
            }
            return TinyAsrNative.load(path("en-es-it-pt.tzf"), path("silero_vad.onnx"))
        }
    }
}

@Keep
internal object TinyAsrNative {
    init {
        System.loadLibrary("pana_tinyasr")
    }

    external fun load(modelPath: ByteArray, vadPath: ByteArray): Long
    external fun open(model: Long): Long
    external fun push(session: Long, input: ShortArray, offset: Int, count: Int): ByteArray
    external fun closeStream(session: Long)
    external fun closeModel(model: Long)
}
