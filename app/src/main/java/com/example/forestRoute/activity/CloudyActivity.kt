package com.example.forestRoute.activity

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.os.Bundle
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.forestRoute.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import android.widget.LinearLayout

class CloudyActivity : AppCompatActivity() {

    // Запасная точка: Владимир, если GPS недоступен
    private val defaultLat = 56.129057
    private val defaultLng = 40.406635

    private lateinit var tvPlace: TextView
    private lateinit var tvIcon: TextView
    private lateinit var tvTemp: TextView
    private lateinit var tvDescription: TextView
    private lateinit var tvFeels: TextView
    private lateinit var tvWind: TextView
    private lateinit var tvHumidity: TextView
    private lateinit var progress: ProgressBar
    private lateinit var tvError: TextView
    private lateinit var hourlyRow: LinearLayout

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) loadByGps() else loadByCoords(defaultLat, defaultLng)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_cloudy)

        tvPlace = findViewById(R.id.tvPlace)
        tvIcon = findViewById(R.id.tvIcon)
        tvTemp = findViewById(R.id.tvTemp)
        tvDescription = findViewById(R.id.tvDescription)
        tvFeels = findViewById(R.id.tvFeels)
        tvWind = findViewById(R.id.tvWind)
        tvHumidity = findViewById(R.id.tvHumidity)
        progress = findViewById(R.id.progress)
        tvError = findViewById(R.id.tvError)
        hourlyRow = findViewById(R.id.hourlyRow)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnRefresh).setOnClickListener { start() }

        //Кнопка для вызова справки
        findViewById<ImageButton>(R.id.btnHelp).setOnClickListener {
            startActivity(
                Intent(this, HelpActivity::class.java)
                    .putExtra(HelpActivity.EXTRA_HELP_FILE, "weather.md")
            )
        }

        start()
    }

    private fun start() {
        val fine = Manifest.permission.ACCESS_FINE_LOCATION
        if (ContextCompat.checkSelfPermission(this, fine) == PackageManager.PERMISSION_GRANTED) {
            loadByGps()
        } else {
            permissionLauncher.launch(fine)
        }
    }

    /** GPS: берём последнюю известную точку, иначе — запасной Владимир. */
    private fun loadByGps() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val last = try {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (e: SecurityException) {
            null
        }

        if (last != null) {
            loadByCoords(last.latitude, last.longitude)
        } else {
            Toast.makeText(this, "Местоположение ещё не определено — показан Владимир", Toast.LENGTH_LONG).show()
            loadByCoords(defaultLat, defaultLng)
        }
    }

    /** Запрос погоды по координатам и отрисовка. */
    private fun loadByCoords(lat: Double, lng: Double) {
        progress.visibility = android.view.View.VISIBLE
        tvError.visibility = android.view.View.GONE

        lifecycleScope.launch {
            val json = withContext(Dispatchers.IO) {
                try {
                    val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lng" +
                            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m" +
                            "&hourly=temperature_2m,precipitation,precipitation_probability,weather_code,wind_speed_10m" +
                            "&forecast_hours=8&timezone=auto"
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    conn.inputStream.bufferedReader().use { it.readText() }
                } catch (e: Exception) {
                    null
                }
            }

            progress.visibility = android.view.View.GONE

            if (json == null) {
                tvError.visibility = android.view.View.VISIBLE
                return@launch
            }

            val current = JSONObject(json).getJSONObject("current")
            val hourly = JSONObject(json).getJSONObject("hourly")
            val times = hourly.getJSONArray("time")
            val prob = hourly.getJSONArray("precipitation_probability")
            val temps = hourly.getJSONArray("temperature_2m")
            val codes = hourly.getJSONArray("weather_code")
            val winds = hourly.getJSONArray("wind_speed_10m")

            renderHourlyText(times, temps, codes, prob, winds)

            val temp = current.getDouble("temperature_2m")
            val feels = current.getDouble("apparent_temperature")
            val humidity = current.getInt("relative_humidity_2m")
            val wind = current.getDouble("wind_speed_10m")
            val code = current.getInt("weather_code")

            val (icon, description) = describe(code)
            tvIcon.text = icon
            tvDescription.text = description
            tvTemp.text = "${temp.toInt()}°"
            tvFeels.text = "${feels.toInt()}°"
            tvWind.text = "${wind.toInt()} км/ч"
            tvHumidity.text = "$humidity%"

            // Название места — по координатам; если не вышло, показываем координаты
            tvPlace.text = try {
                Geocoder(this@CloudyActivity, Locale.getDefault())
                    .getFromLocation(lat, lng, 1)
                    ?.firstOrNull()?.locality
                    ?: String.format(Locale.US, "%.2f, %.2f", lat, lng)
            } catch (e: Exception) {
                String.format(Locale.US, "%.2f, %.2f", lat, lng)
            }
        }
    }

    private fun renderHourlyText(
        times: org.json.JSONArray,
        temps: org.json.JSONArray,
        codes: org.json.JSONArray,
        prob: org.json.JSONArray,
        winds: org.json.JSONArray
    ) {
        hourlyRow.removeAllViews()

        for (i in 0 until times.length()) {
            val hourText = times.getString(i).substringAfter('T', "—").take(5)
            val temp = temps.optInt(i, 0)
            val description = describe(codes.optInt(i, -1)).second
            val chance = prob.optInt(i, 0)
            val wind = winds.optInt(i, 0)

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = (12 * resources.displayMetrics.density).toInt()
                }
                background = getDrawable(R.drawable.bg_weather_card)
                setPadding((14 * resources.displayMetrics.density).toInt(),
                    (10 * resources.displayMetrics.density).toInt(),
                    (14 * resources.displayMetrics.density).toInt(),
                    (10 * resources.displayMetrics.density).toInt())
            }

            fun label(size: Float, color: Int, text: String, bold: Boolean = false) =
                TextView(this).apply {
                    this.text = text
                    textSize = size
                    setTextColor(color)
                    gravity = android.view.Gravity.CENTER
                    typeface = if (bold) android.graphics.Typeface.DEFAULT_BOLD else typeface
                }

            card.addView(label(12f, 0xFFD6E4F0.toInt(), hourText))
            card.addView(label(20f, 0xFFFFFFFF.toInt(), "$temp°", bold = true))
            card.addView(label(12f, 0xFFEAF2FA.toInt(), description))
            card.addView(label(11f, 0xFFD6E4F0.toInt(), "☔ $chance%"))
            card.addView(label(11f, 0xFFD6E4F0.toInt(), "$wind км/ч"))

            hourlyRow.addView(card)
        }
    }

    /** Код погоды WMO -> иконка и подпись. */
    private fun describe(code: Int): Pair<String, String> = when (code) {
        0 -> "☀" to "Ясно"
        in 1..2 -> "🌤" to "Малооблачно"
        3 -> "☁" to "Пасмурно"
        in 45..48 -> "🌫" to "Туман"
        in 51..57 -> "🌦" to "Морось"
        in 61..67 -> "🌧" to "Дождь"
        in 71..77 -> "🌨" to "Снег"
        in 80..82 -> "🌦" to "Ливень"
        in 85..86 -> "🌨" to "Снегопад"
        in 95..99 -> "⛈" to "Гроза"
        else -> "🌡" to "Погода"
    }
}
