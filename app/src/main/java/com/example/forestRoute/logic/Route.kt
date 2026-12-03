package com.example.forestRoute.logic

import android.app.Activity
import android.content.Intent
import android.util.Log
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.forestRoute.R
import com.example.forestRoute.activity.MapPickerActivity
import com.example.forestRoute.activity.RouteMapActivity
import com.example.forestRoute.activity.RouteStartActivity
import com.example.forestRoute.data.DangerTypeRepository
import com.example.forestRoute.data.GraphRepository
import com.example.forestRoute.data.RouteResult
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class Route (private val activity: AppCompatActivity) {

    // id выбранного типа опасности
    var selectedRouteId: Int? = null
        private set

    // широта выбранной точки на карте
    var selectedLat: Double? = null
    // долгота выбранной точки на карте
    var selectedLng: Double? = null

    //  Отдельно начало и конец
    var startLat: Double? = null
    var startLng: Double? = null
    var endLat: Double? = null
    var endLng: Double? = null

    //список кнопок (id) типов передвижения
    private val routeButtons = listOf(
        R.id.btnModeWalk,
        R.id.btnModeBike,
        R.id.btnModeCar,
    )

    //Поле для логики загрузки
    private var loadingDialog: androidx.appcompat.app.AlertDialog? = null

    private val dotHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var dotCount = 0

    // id типов диких животных из вашей таблицы DangerType — подставьте свои
    private val animalTypeIds = setOf(3L)
    private fun isAnimal(typeId: Long) = typeId in animalTypeIds

    // Название типа опасности по его id
    private fun dangerName(typeId: Long): String = when (typeId) {
        DangerTypeRepository.ANIMALS.id -> "Дикие животные"
        else -> "Опасность (${DangerTypeRepository.nameFor(typeId)})"
    }

    init {
        activity.findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            backMap();
        }

        routeButtons.forEach { id -> activity.findViewById<MaterialButton>(id).setOnClickListener { selectedRoute(id) } }

        activity.findViewById<View>(R.id.btnStartPickOnMap).setOnClickListener {
            mapPickerLauncherStart.launch(Intent(activity, MapPickerActivity::class.java))
        }

        activity.findViewById<View>(R.id.btnEndPickOnMap).setOnClickListener {
            mapPickerLauncherEnd.launch(Intent(activity, MapPickerActivity::class.java))
        }

        activity.findViewById<MaterialButton>(R.id.btnBuildRoute).setOnClickListener { buildRoute() }
    }


    //Лаунчер экрана выбора начальной точки на карте
    //При успехе - сохранение координат и показ их на экране
    private val mapPickerLauncherStart = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val lat = result.data?.getDoubleExtra(MapPickerActivity.EXTRA_LAT, 0.0)
            val lng = result.data?.getDoubleExtra(MapPickerActivity.EXTRA_LNG, 0.0)
            if (lat != null && lng != null) {
                selectedLat = lat
                selectedLng = lng
                showStartCoordinates(lat, lng)
            }
        }
    }

    //Лаунчер экрана выбора конечной точки на карте
    //При успехе - сохранение координат и показ их на экране
    private val mapPickerLauncherEnd = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val lat = result.data?.getDoubleExtra(MapPickerActivity.EXTRA_LAT, 0.0)
            val lng = result.data?.getDoubleExtra(MapPickerActivity.EXTRA_LNG, 0.0)
            if (lat != null && lng != null) {
                selectedLat = lat
                selectedLng = lng
                showEndCoordinates(lat, lng)
            }
        }
    }

    //Показ выбранной начальной точки с координатами
    private fun showStartCoordinates(lat: Double, lng: Double) {
        startLat = lat
        startLng = lng
        val tv = activity.findViewById<TextInputEditText>(R.id.etStartCoords)
        tv.setText(String.format(Locale.US, "%.6f, %.6f", lat, lng))
    }

    //Показ выбранной точки с координатами
    private fun showEndCoordinates(lat: Double, lng: Double) {
        endLat = lat
        endLng = lng
        val tv = activity.findViewById<TextInputEditText>(R.id.etEndCoords)
        tv.setText(String.format(Locale.US, "%.6f, %.6f", lat, lng))
    }

    //Обработка нажатия кнопки вида передвижения
    private fun selectedRoute(id: Int) {
        routeButtons.forEach { activity.findViewById<MaterialButton>(it).isSelected = false }
        activity.findViewById<MaterialButton>(id).isSelected = true
        selectedRouteId = id
    }

    // Режим графа по выбранной кнопке; null — если ничего не выбрано
    private fun selectedMode(): Int? = when (selectedRouteId) {
        R.id.btnModeWalk -> TrailGraph.MODE_WALK
        R.id.btnModeBike -> TrailGraph.MODE_BIKE
        R.id.btnModeCar -> TrailGraph.MODE_CAR
        else -> null
    }

    //Валидация координат
    private fun hasValidCoordinates(): Boolean {
        return startLat != null && startLng != null && endLat != null && endLng != null
    }

    // Парсинг координат из строки
    private fun parseCoordinates(text: String): Pair<Double, Double>? {
        val parts = text.trim().split(",")
        if (parts.size != 2) return null

        return try {
            val lat = parts[0].trim().toDouble()
            val lng = parts[1].trim().toDouble()
            Pair(lat, lng)
        } catch (e: NumberFormatException) {
            null
        }
    }

    private fun setRouteControlsEnabled(enabled: Boolean) {
        activity.findViewById<View>(R.id.btnBuildRoute).isEnabled = enabled
    }

    //Построение маршрута
    private fun buildRoute() {
        if (!hasValidCoordinates()) {
            Toast.makeText(activity, "Выберите обе точки маршрута", Toast.LENGTH_SHORT).show()
            return
        }

        val mode = selectedMode() ?: run {
            Toast.makeText(activity, "Выберите тип передвижения", Toast.LENGTH_SHORT).show()
            return
        }

        val startText = activity.findViewById<TextInputEditText>(R.id.etStartCoords).text.toString()
        val endText = activity.findViewById<TextInputEditText>(R.id.etEndCoords).text.toString()

        val (startLat, startLng) = parseCoordinates(startText) ?: run {
            Toast.makeText(activity, "Некорректные координаты начала", Toast.LENGTH_SHORT).show()
            return
        }

        val (endLat, endLng) = parseCoordinates(endText) ?: run {
            Toast.makeText(activity, "Некорректные координаты конца", Toast.LENGTH_SHORT).show()
            return
        }

        Log.d("Route", "Строим маршрут: [$startLat, $startLng] -> [$endLat, $endLng]")

        activity.lifecycleScope.launch(Dispatchers.Main) {

            // блокируем кнопку, чтобы не запустить расчёт дважды
            setRouteControlsEnabled(false)
            showLoading()

            val outcome: Pair<List<RouteResult>, RouteDecision?>? = withContext(Dispatchers.IO) {
                val graph = GraphRepository.openGraph(activity.applicationContext)
                val variants = RouteBuilder.buildRouteVariants(
                    graph, mode, startLat, startLng, endLat, endLng)
                if (variants.isEmpty()) null
                else {
                    val repo = com.example.forestRoute.data.HazardRepository(activity.applicationContext)
                    val hazards = repo.getAll().map { h ->
                        Triple(
                            Pair(h.location.coordinate.y, h.location.coordinate.x),
                            h.radius,
                            h.dangerTypeId
                        )
                    }
                    val planner = RouteSafetyPlanner()
                    val decision = planner.plan(
                        variants.map { v -> v.points },
                        hazards,
                        isAnimal = { typeId -> isAnimal(typeId) }
                    )
                    variants to decision
                }
            }

            hideLoading()
            setRouteControlsEnabled(true)

            when {
                outcome == null ->
                    Toast.makeText(activity, "Маршрут не проложен: точки не связаны сетью троп", Toast.LENGTH_LONG).show()
                else -> {
                    val (variants, decision) = outcome
                    val result = variants[decision?.chosenIndex ?: 0]
                    Log.d("Route", "Выбран вариант ${decision?.chosenIndex?.plus(1) ?: 1} из ${variants.size}: " +
                            "${"%.0f".format(result.distanceMeters)} м")
                    openRouteMap(result, mode, startLat, startLng, endLat, endLng, decision)
                }
            }
        }
    }

    private fun openRouteMap(
        result: RouteResult,
        mode: Int,
        sLat: Double,
        sLng: Double,
        eLat: Double,
        eLng: Double,
        decision: RouteDecision?
    ) {
        val intent = Intent(activity, RouteStartActivity::class.java)
        intent.putExtra(RouteMapActivity.EXTRA_ROUTE_LAT, DoubleArray(result.points.size) { result.points[it].first })
        intent.putExtra(RouteMapActivity.EXTRA_ROUTE_LNG, DoubleArray(result.points.size) { result.points[it].second })
        intent.putExtra(RouteMapActivity.EXTRA_DISTANCE, result.distanceMeters.toDouble())
        intent.putExtra(RouteMapActivity.EXTRA_MODE, mode)
        intent.putExtra(RouteMapActivity.EXTRA_TAIL_START, result.startTailMeters)
        intent.putExtra(RouteMapActivity.EXTRA_TAIL_END, result.endTailMeters)
        intent.putExtra(RouteMapActivity.EXTRA_START_LAT, sLat)
        intent.putExtra(RouteMapActivity.EXTRA_START_LNG, sLng)
        intent.putExtra(RouteMapActivity.EXTRA_END_LAT, eLat)
        intent.putExtra(RouteMapActivity.EXTRA_END_LNG, eLng)

        val hazards = decision?.hazards ?: emptyList()
        intent.putExtra(RouteMapActivity.EXTRA_HAZARD_NAMES,
            Array(hazards.size) { dangerName(hazards[it].dangerTypeId) })
        intent.putExtra(RouteMapActivity.EXTRA_HAZARD_DISTANCES,
            DoubleArray(hazards.size) { hazards[it].distanceM })
        intent.putExtra(RouteMapActivity.EXTRA_HAZARD_ANIMAL,
            BooleanArray(hazards.size) { isAnimal(hazards[it].dangerTypeId) })

        intent.putExtra(RouteMapActivity.EXTRA_ANIMAL_WARNING, decision?.animalWarning)
        intent.putExtra(RouteMapActivity.EXTRA_FALLBACK, decision?.fallback ?: false)

        activity.startActivity(intent)
    }

    //Логика загрузки
    private fun showLoading() {
        val view = activity.layoutInflater.inflate(R.layout.dialog_route_loading, null)
        loadingDialog = androidx.appcompat.app.AlertDialog.Builder(activity)
            .setView(view)
            .setCancelable(false)
            .create()

        loadingDialog?.window?.let { win ->
            // полностью прозрачный фон окна
            win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            // затемнение под диалогом: 0 — без затемнения, 0.6 — заметная вуаль
            win.attributes = win.attributes.also { it.dimAmount = 0.45f }
            win.setDimAmount(0.45f) // на всякий случай явным методом
        }

        loadingDialog?.show()
        dotHandler.post(dotRunnable)
    }

    private fun hideLoading() {
        dotHandler.removeCallbacks(dotRunnable)
        loadingDialog?.dismiss()
        loadingDialog = null
    }


    private val dotRunnable = object : Runnable {
        override fun run() {
            dotCount = (dotCount + 1) % 4
            loadingDialog?.findViewById<TextView>(R.id.tvLoadingText)
                ?.text = "Строим маршрут" + ".".repeat(dotCount)
            dotHandler.postDelayed(this, 350)
        }
    }


    //сброс формы в исходное состояние
    private fun resetForm() {
        routeButtons.forEach { activity.findViewById<MaterialButton>(it).isSelected = false }
        selectedRouteId = null
        startLat = null
        startLng = null
        endLat = null
        endLng = null
    }

    private fun backMap() {
        activity.finish()
    }
}