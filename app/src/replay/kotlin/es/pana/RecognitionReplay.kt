package es.pana

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Replays raw PCM16 LE, mono at 16 kHz. Include trailing silence to exercise live endpointing. */
internal fun RecognitionStream.replayPcm(
    input: InputStream,
    chunkSamples: Int = RECOGNITION_SAMPLE_RATE / 10,
    awaitingWake: () -> Boolean = { false },
    beforeChunk: (samplesRead: Long) -> Unit = {},
    onFinal: (FinalUtterance) -> Unit,
) {
    require(chunkSamples > 0)
    val bytes = ByteArray(chunkSamples * Short.SIZE_BYTES)
    val pcm = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    val samples = ShortArray(chunkSamples)
    var samplesRead = 0L
    while (true) {
        var size = 0
        while (size < bytes.size) {
            val read = input.read(bytes, size, bytes.size - size)
            if (read < 0) break
            size += read
        }
        if (size == 0) return
        require(size % Short.SIZE_BYTES == 0) { "Incomplete PCM16 sample" }
        val count = size / Short.SIZE_BYTES
        pcm.rewind()
        pcm.get(samples, 0, count)
        samplesRead += count
        beforeChunk(samplesRead)
        accept(samples, count, awaitingWake()).forEach(onFinal)
    }
}
