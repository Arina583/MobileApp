package com.example.forestRoute.activity

import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.forestRoute.R
import com.example.forestRoute.logic.HourWeather
import com.example.forestRoute.logic.WeatherProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline
import java.util.Locale

class RouteStartActivity : AppCompatActivity() {

    private lateinit var mapView: MapView


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_route_start)

        mapView = findViewById(R.id.mapViewPreview)

        val mapApi = com.example.forestRoute.api.MapApi(this)
        mapApi.setupMap(mapView)   // та же настройка, что и на экране навигации

        mapView.setMultiTouchControls(false)   // без зума пальцами

        val latArray = intent.getDoubleArrayExtra(RouteMapActivity.EXTRA_ROUTE_LAT) ?: doubleArrayOf()
        val lngArray = intent.getDoubleArrayExtra(RouteMapActivity.EXTRA_ROUTE_LNG) ?: doubleArrayOf()

        if (latArray.size >= 2 && latArray.size == lngArray.size) {
            val points = latArray.mapIndexed { i, lat -> GeoPoint(lat, lngArray[i]) }

            val line = Polyline(mapView)
            line.setPoints(points)
            line.outlinePaint.apply {
                color = Color.parseColor("#1E6FE0")
                strokeWidth = 12f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            mapView.overlays.add(line)

            val bounds = BoundingBox.fromGeoPoints(points).increaseByScale(1.25f)
            mapView.post {
                mapView.zoomToBoundingBox(bounds, false, 40)
                mapView.invalidate()
            }
        }



        val distanceMeters = intent.getDoubleExtra(RouteMapActivity.EXTRA_DISTANCE, 0.0)
        val mode = intent.getIntExtra(RouteMapActivity.EXTRA_MODE, 0)
        val startLat = intent.getDoubleExtra(RouteMapActivity.EXTRA_START_LAT, 0.0)
        val startLng = intent.getDoubleExtra(RouteMapActivity.EXTRA_START_LNG, 0.0)
        val endLat = intent.getDoubleExtra(RouteMapActivity.EXTRA_END_LAT, 0.0)
        val endLng = intent.getDoubleExtra(RouteMapActivity.EXTRA_END_LNG, 0.0)

        val animalWarning = intent.getStringExtra(RouteMapActivity.EXTRA_ANIMAL_WARNING)
        val fallback = intent.getBooleanExtra(RouteMapActivity.EXTRA_FALLBACK, false)

        if (fallback || animalWarning != null) {
            showRouteWarningsDialog(fallback, animalWarning)
        }

        findViewById<TextView>(R.id.tvDistance).text = formatDistance(distanceMeters)
        findViewById<TextView>(R.id.tvTime).text = formatTime(estimateSeconds(distanceMeters, mode))
        findViewById<TextView>(R.id.tvComplexity).text = complexity(distanceMeters)

        findViewById<TextView>(R.id.tvStartCoords).text =
            String.format(Locale.US, "%.6f, %.6f", startLat, startLng)
        findViewById<TextView>(R.id.tvEndCoords).text =
            String.format(Locale.US, "%.6f, %.6f", endLat, endLng)

        findViewById<MaterialCardView>(R.id.cardHazards).setOnClickListener {
            showHazardsListDialog()
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnHelp).setOnClickListener {
            Toast.makeText(this, "Маршрут построен по безопасным тропам", Toast.LENGTH_SHORT).show()
        }

        findViewById<MaterialButton>(R.id.btnStartRoute).setOnClickListener {
            val intent = Intent(this, RouteMapActivity::class.java)
            intent.putExtras(this.intent.getExtras() ?: Bundle()) // пересылаем все экстра как есть
            startActivity(intent)
            finish()
        }

        //Кнопка для вызова справки
        findViewById<ImageButton>(R.id.btnHelp).setOnClickListener {
            startActivity(
                Intent(this, HelpActivity::class.java)
                    .putExtra(HelpActivity.EXTRA_HELP_FILE, "metrics.md")
            )
        }

        loadWeather(
            (startLat + endLat) / 2.0,
            (startLng + endLng) / 2.0
        )
    }

    private fun loadWeather(lat: Double, lon: Double) {
        lifecycleScope.launch(Dispatchers.Main) {
            val forecast = WeatherProvider.fetchHourly(lat, lon)
            if (forecast == null) {
                // без сети не мешаем: карточка остаётся пустой
                findViewById<android.view.View>(R.id.scrollWeather).visibility =
                    android.view.View.GONE
            } else {
                renderWeather(forecast)
            }
        }
    }

    private fun renderWeather(forecast: List<HourWeather>) {
        val container = findViewById<android.widget.LinearLayout>(R.id.containerWeather)
        val density = resources.displayMetrics.density

        for (i in forecast.indices) {
            val h = forecast[i]
            val row = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                setPadding(
                    (14 * density).toInt(), (10 * density).toInt(),
                    (14 * density).toInt(), (10 * density).toInt())
            }

            fun label(text: String, size: Float, color: Int, bold: Boolean = false) =
                TextView(this@RouteStartActivity).apply {
                    this.text = text
                    textSize = size
                    setTextColor(color)
                    paint.isFakeBoldText = bold
                }

            row.addView(label(if (i == 0) "Сейчас" else h.time, 13f, 0xFF6B7A6B.toInt()))
            row.addView(label("${h.tempC}°", 20f, 0xFF2B332B.toInt(), bold = true))
            row.addView(label(h.description, 12f, 0xFF3E4A3D.toInt()))
            row.addView(label("☔ ${h.precipProb}%", 11f, 0xFF1E6FE0.toInt()))
            row.addView(label("${h.windKmh} км/ч", 11f, 0xFF6B7A6B.toInt()))

            container.addView(row)
        }
    }

    private fun showRouteWarningsDialog(fallback: Boolean, animalWarning: String?) {
        val view = layoutInflater.inflate(R.layout.dialog_route_hazards, null)
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(view)
            .setCancelable(true)
            .create()
        dialog.window?.let { win ->
            win.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            win.attributes = win.attributes.also { it.dimAmount = 0.45f }
        }

        val hasBlocking = fallback
        val color = if (hasBlocking) 0xFFD32F2F.toInt() else 0xFFC9A227.toInt()
        view.findViewById<android.view.View>(R.id.flBadge).background =
            android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(color)
            }

        view.findViewById<TextView>(R.id.tvDialogTitle).text =
            if (hasBlocking) "Внимание" else "Осторожно на маршруте"

        val messages = buildList {
            if (fallback) add("Идеального маршрута нет: показан путь с минимальными рисками.")
            animalWarning?.let { add(it) }
        }
        view.findViewById<TextView>(R.id.tvDialogMessage).apply {
            text = messages.joinToString("\n\n")
            visibility = android.view.View.VISIBLE
        }

        view.findViewById<MaterialButton>(R.id.btnDialogClose).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun showHazardsListDialog() {
        val names = intent.getStringArrayExtra(RouteMapActivity.EXTRA_HAZARD_NAMES) ?: emptyArray()
        val dists = intent.getDoubleArrayExtra(RouteMapActivity.EXTRA_HAZARD_DISTANCES) ?: doubleArrayOf()
        val animals = intent.getBooleanArrayExtra(RouteMapActivity.EXTRA_HAZARD_ANIMAL) ?: BooleanArray(0)

        val view = layoutInflater.inflate(R.layout.dialog_route_hazards, null)
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(view)
            .setCancelable(true)
            .create()
        dialog.window?.let { win ->
            win.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            win.attributes = win.attributes.also { it.dimAmount = 0.45f }
        }

        view.findViewById<android.view.View>(R.id.flBadge).background =
            android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(if (names.isEmpty()) 0xFF4C6B3C.toInt() else 0xFFC9A227.toInt())
            }

        view.findViewById<TextView>(R.id.tvDialogTitle).text =
            if (names.isEmpty()) "Маршрут чистый" else "Опасности вдоль маршрута"

        val container = view.findViewById<android.widget.LinearLayout>(R.id.containerHazards)
        if (names.isEmpty()) {
            view.findViewById<TextView>(R.id.tvDialogMessage).apply {
                text = "Опасностей в коридоре маршрута не обнаружено."
                visibility = android.view.View.VISIBLE
            }
        } else {
            for (i in names.indices) {
                container.addView(makeHazardRow(names[i], dists[i], animals.getOrNull(i) == true))
            }
            view.findViewById<TextView>(R.id.tvDialogNote).apply {
                text = "Жёлтое — предупреждение (животные), красное — маршрут обходится стороной."
                visibility = android.view.View.VISIBLE
            }
        }

        view.findViewById<MaterialButton>(R.id.btnDialogClose).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun makeHazardRow(name: String, distanceM: Double, animal: Boolean): android.view.View {
        val ctx = this
        val row = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, 10, 0, 10)
        }
        val dot = android.view.View(ctx).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(12, 12).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(if (animal) 0xFFC9A227.toInt() else 0xFFD32F2F.toInt())
            }
        }
        val text = TextView(ctx).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 12
            }
            text = "$name — примерно ${"%.0f".format(distanceM)} м от трассы"
            textSize = 14f
            setTextColor(0xFF3E4A3D.toInt())
        }
        row.addView(dot)
        row.addView(text)
        return row
    }

    /** Средняя скорость по режиму, м/с — как в RouteMapActivity. */
    private fun estimateSeconds(distance: Double, mode: Int): Double {
        val speed = when (mode) {
            1 -> 4.0   // вело ~14 км/ч
            2 -> 15.0  // авто ~54 км/ч
            else -> 1.39 // пешком 5 км/ч
        }
        return distance / speed
    }

    private fun complexity(distance: Double): String = when {
        distance < 3000 -> "Низкая"
        distance < 10000 -> "Средняя"
        else -> "Высокая"
    }

    private fun formatDistance(meters: Double): String =
        if (meters >= 1000)
            String.format(Locale.US, "%.2f км", meters / 1000)
        else
            String.format(Locale.US, "%.0f м", meters)

    private fun formatTime(seconds: Double): String {
        val totalMin = (seconds / 60).toInt()
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) "${h}ч $m мин" else "$m мин"
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
    }

    override fun onDestroy() {
        mapView.onDetach()
        super.onDestroy()
    }

}
