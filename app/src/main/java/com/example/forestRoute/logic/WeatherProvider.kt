package com.example.forestRoute.logic

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Прогноз на один час. */
data class HourWeather(
    val time: String,            // "22:00"
    val tempC: Int,              // температура
    val precipProb: Int,         // вероятность осадков, %
    val windKmh: Int,            // ветер, км/ч
    val description: String      // «Ясно», «Дождь», ...
)

object WeatherProvider {

    private const val TAG = "WeatherProvider"
    private const val HOURS = 8

    /** Карта WMO-кодов Open-Meteo в человеческий текст. */
    private fun describe(code: Int): String = when (code) {
        0 -> "Ясно"
        in 1..2 -> "Малооблачно"
        3 -> "Пасмурно"
        in 45..48 -> "Туман"
        in 51..57 -> "Морось"
        in 61..67, in 80..82 -> "Дождь"
        in 71..77, in 85..86 -> "Снег"
        in 95..99 -> "Гроза"
        else -> "Переменно"
    }

    /**
     * Прогноз на HOURS часов от точки (lat, lon).
     * null — нет сети или сервер не ответил.
     */
    suspend fun fetchHourly(lat: Double, lon: Double): List<HourWeather>? =
        withContext(Dispatchers.IO) {
            try {
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast" +
                            "?latitude=$lat&longitude=$lon" +
                            "&hourly=temperature_2m,precipitation_probability,wind_speed_10m,weather_code" +
                            "&forecast_hours=$HOURS&timezone=auto"
                )
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val root = JSONObject(body)
                val hourly = root.getJSONObject("hourly")
                val times = hourly.getJSONArray("time")
                val temps = hourly.getJSONArray("temperature_2m")
                val prec = hourly.getJSONArray("precipitation_probability")
                val wind = hourly.getJSONArray("wind_speed_10m")
                val codes = hourly.getJSONArray("weather_code")

                (0 until times.length()).map { i ->
                    HourWeather(
                        time = times.getString(i).substring(11),   // "2026-12-02T22:00" → "22:00"
                        tempC = temps.getInt(i),
                        precipProb = prec.optInt(i, 0),
                        windKmh = wind.optInt(i, 0),
                        description = describe(codes.optInt(i, -1))
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Погода не получена: ${e.message}")
                null
            }
        }
}
