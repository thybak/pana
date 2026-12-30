package es.pana

import org.json.JSONArray

/** Reassembles the pinned C API's word events until the live decoder closes the turn. */
internal class TinyAsrEvents(private val binaryReply: Boolean = false) {
    private val pending = StringBuilder()
    private var discardedText = false

    fun accept(json: String, onFinal: (FinalUtterance) -> Unit) {
        if (json == "[]") return
        val events = JSONArray(json)
        for (index in 0 until events.length()) {
            val event = events.getJSONObject(index)
            when (event.getString("type")) {
                "commit" -> {
                    val words = event.getJSONArray("words")
                    for (wordIndex in 0 until words.length()) {
                        val word = words.getJSONObject(wordIndex)
                        if (pending.isNotEmpty() && !word.optBoolean("join")) pending.append(' ')
                        pending.append(word.getString("text"))
                    }
                }
                "turn_boundary" -> {
                    val text = pending.toString()
                    pending.clear()
                    val complete = event.getBoolean("complete")
                    // The pinned head often under-scores an isolated answer. Require its vote
                    // for this short speech span, a full pause, and an exact yes/no transcript.
                    val shortReply = binaryReply && event.optDouble("short_reply_score", 0.0) >= MIN_SHORT_REPLY_SCORE &&
                        isolatedReply.matches(text)
                    if (text.isNotBlank()) {
                        if ((complete || shortReply) && !discardedText) onFinal(FinalUtterance(text))
                        else if (binaryReply) discardedText = true
                    }
                }
                // EOU is a prediction, partial is provisional, and replace requires an unused option.
                "eou", "partial", "replace" -> Unit
            }
        }
    }

    private companion object {
        const val MIN_SHORT_REPLY_SCORE = 0.25
        val isolatedReply = Regex("(?:s[ií]|no)[.!]?", RegexOption.IGNORE_CASE)
    }
}
