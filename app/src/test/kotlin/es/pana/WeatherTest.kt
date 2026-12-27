package es.pana

import org.json.JSONObject
import org.junit.Test
import java.time.Instant

class WeatherTest {
    @Test fun missingLocationSkipsNetwork() {
        check(Weather.forecast("") { error("Unexpected request") }.startsWith("Indica"))
    }

    @Test fun unknownLocationSkipsForecast() {
        var calls = 0
        val answer = Weather.forecast("xyz") { calls++; JSONObject() }
        check(calls == 1 && answer.startsWith("No encuentro"))
    }

    @Test fun springTimeChange() {
        // Paris skips from 01:59 to 03:00 on this date.
        val start = Instant.parse("2026-03-28T23:00:00Z").epochSecond
        val times = (0..3).joinToString { (start + it * 3600).toString() }
        val data = JSONObject("""
            {
              "current": {"temperature_2m": 10.6, "weather_code": 3},
              "hourly": {
                "time": [$times],
                "temperature_2m": [10, 9.4, 8, 7],
                "precipitation_probability": [0, 10, 20, 30]
              }
            }
        """)
        val answer = Weather.forecast("parís") { url ->
            if (url.contains("/search?")) {
                check(url.contains("name=par%C3%ADs&"))
                JSONObject("""{"results":[{"name":"París","country":"Francia",
                    "latitude":48.86,"longitude":2.35,"timezone":"Europe/Paris"}]}""")
            } else {
                check(url.contains("latitude=48.86&longitude=2.35&"))
                data
            }
        }
        check(answer == """
            París, Francia, 11 grados, cubierto.
            A las 1, 9 grados y 10 % de probabilidad de precipitación.
            A las 3, 8 grados y 20 % de probabilidad de precipitación.
            A las 4, 7 grados y 30 % de probabilidad de precipitación.
        """.trimIndent())
    }
}
