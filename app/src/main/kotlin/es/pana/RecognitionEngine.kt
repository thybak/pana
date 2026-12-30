package es.pana

internal const val RECOGNITION_SAMPLE_RATE = 16_000

/** Owns the loaded model for one listening session. Close all streams before closing the engine. */
internal interface RecognitionEngine : AutoCloseable {
    fun openStream(withWakeDetection: Boolean = false): RecognitionStream

    /** A fresh stream for a spoken yes/no answer, with no wake detection. */
    fun openBinaryReplyStream(): RecognitionStream = openStream()
}

/** Calls are serialized. Input is mono PCM16 at 16 kHz; the caller reuses the buffer. */
internal interface RecognitionStream : AutoCloseable {
    /**
     * Consumes the first [count] samples without retaining the buffer. Returns completed
     * utterances in order. Wake evidence, if supported and requested, belongs to each
     * utterance. Once [awaitingWake] becomes false it stays false for this stream.
     */
    fun accept(samples: ShortArray, count: Int, awaitingWake: Boolean): List<FinalUtterance>
}

internal data class FinalUtterance(val text: String, val wakeMatched: Boolean = false)

// A synchronous decoder may finish after the capture was cancelled, expired or lost its route.
internal inline fun RecognitionStream.acceptWhileCurrent(
    samples: ShortArray,
    count: Int,
    awaitingWake: Boolean = false,
    isCurrent: () -> Boolean,
): List<FinalUtterance> {
    if (!isCurrent()) return emptyList()
    val results = accept(samples, count, awaitingWake)
    return if (isCurrent()) results else emptyList()
}
