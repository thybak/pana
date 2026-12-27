package es.pana

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToLong

internal object Weather {
    fun forecast(location: String, request: (String) -> JSONObject = ::getJson): String {
        if (location.isBlank()) return "Indica la localidad. Por ejemplo, ¿qué tiempo hace en París?"
        return try {
            val name = URLEncoder.encode(location, "UTF-8")
            val search = request("https://geocoding-api.open-meteo.com/v1/search?name=$name&count=1&language=es")
            val place = search.optJSONArray("results")?.optJSONObject(0)
                ?: return "No encuentro esa localidad. Prueba con otro nombre."
            val latitude = place.getDouble("latitude")
            val longitude = place.getDouble("longitude")
            val zone = ZoneId.of(place.getString("timezone"))
            val label = listOf(place.getString("name"), place.optString("country"))
                .filter { it.isNotBlank() }.joinToString(", ")
            val data = request("https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude" +
                "&current=temperature_2m,weather_code&hourly=temperature_2m,precipitation_probability" +
                "&forecast_hours=5&timeformat=unixtime")
            format(data, label, zone)
        } catch (_: Exception) {
            "Sin previsión disponible."
        }
    }

    private fun getJson(url: String): JSONObject {
        val connection = URI.create(url).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            val data = connection.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(data)
        } finally {
            connection.disconnect()
        }
    }

    private fun format(root: JSONObject, label: String, zone: ZoneId): String = buildString {
        val now = root.getJSONObject("current")
        val sky = when (now.getInt("weather_code")) {
            0 -> "despejado"
            1, 2 -> "algo de nubosidad"
            3 -> "cubierto"
            in 4..48 -> "niebla"
            in 95..Int.MAX_VALUE -> "tormenta"
            in 71..77, in 85..94 -> "nieve"
            else -> "precipitaciones"
        }
        append("$label, ${now.getDouble("temperature_2m").roundToLong()} grados, $sky.")
        val hours = root.getJSONObject("hourly")
        for (i in 1..3) {
            val time = Instant.ofEpochSecond(hours.getJSONArray("time").getLong(i))
            val degrees = hours.getJSONArray("temperature_2m").getDouble(i).roundToLong()
            val rain = hours.getJSONArray("precipitation_probability").getInt(i)
            append("\nA las ${time.atZone(zone).hour}, $degrees grados y $rain % de probabilidad de precipitación.")
        }
    }
}
