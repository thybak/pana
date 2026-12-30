package es.pana

import org.json.JSONArray

/** Reassembles the pinned C API's word events until the live decoder closes the turn. */
internal class TinyAsrEvents {
    private val pending = StringBuilder()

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
                    if (event.getBoolean("complete") && text.isNotBlank()) onFinal(FinalUtterance(text))
                }
                // EOU is a prediction, partial is provisional, and replace requires an unused option.
                "eou", "partial", "replace" -> Unit
            }
        }
    }
}
