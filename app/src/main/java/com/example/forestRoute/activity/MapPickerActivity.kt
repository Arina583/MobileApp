package com.example.forestRoute.activity

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.forestRoute.R
import com.example.forestRoute.api.MapApi
import com.example.forestRoute.data.GraphRepository
import com.example.forestRoute.logic.TrailGraph
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay

class MapPickerActivity : AppCompatActivity() {

    private lateinit var mapView: MapView
    private lateinit var mapApi: MapApi

    private var graph: TrailGraph? = null

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            centerOnMyLocation()
        }
        // если пользователь отказался — карта остаётся на стандартном центре
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_map_picker)

        mapView = findViewById(R.id.map_view)
        mapApi = MapApi(this)
        mapApi.setupMap(mapView)
        mapApi.showHazards(mapView)

        // 1. Растровый слой Cyclosm (свой tile source вместо стандартных)
        val cyclosm = XYTileSource(
            "Cyclosm",
            0, 20, 256, ".png",
            arrayOf("https://a.tile-cyclosm.openstreetmap.fr/cyclosm/")
        )
        mapView.setTileSource(cyclosm)

        // 2. Стартовая точка и зум (Владимир, z=10) — osmdroid: контроллер и GeoPoint(lat, lon)
        val controller = mapView.controller
        controller.setZoom(10.0)
        controller.setCenter(GeoPoint(56.129057, 40.406635))

        // 3. Клик по карте — возвращаем координаты
        mapView.overlays.add(
            MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(point: GeoPoint?): Boolean {
                    if (point != null) returnResult(point.latitude, point.longitude)
                    return true
                }

                override fun longPressHelper(point: GeoPoint?): Boolean = false
            })
        )

        findViewById<MaterialButton>(R.id.btnCancelPick).setOnClickListener { finish() }

        // 4. Центрирование на текущем местоположении
        if (hasLocationPermission()) {
            centerOnMyLocation()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }

        lifecycleScope.launch(Dispatchers.Default) {
            val g = GraphRepository.openGraph(applicationContext)
            withContext(Dispatchers.Main) {
                graph = g
                drawRoute()
            }
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission") // вызывается только после проверки разрешений
    private fun centerOnMyLocation() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )

        var last: Location? = null
        for (provider in providers) {
            try {
                val loc = lm.getLastKnownLocation(provider)
                if (loc != null && (last == null || loc.time > last.time)) last = loc
            } catch (e: IllegalArgumentException) {
                // провайдер недоступен — пробуем следующий
            }
        }

        last?.let { loc ->
            mapView.controller.setZoom(15.0)
            mapView.controller.setCenter(GeoPoint(loc.latitude, loc.longitude))
        }
    }

    private fun drawRoute() {
        val g = graph ?: return   // граф ещё не готов — метод вызовется снова из корутины
        // здесь ваш существующий код: buildRoute, полилиния, дистанция
    }

    override fun onPause() {
        super.onPause()
        if (::mapView.isInitialized) mapView.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::mapView.isInitialized) mapView.onResume()
    }

    private fun returnResult(latitude: Double, longitude: Double) {
        setResult(RESULT_OK, Intent().apply {
            putExtra(EXTRA_LAT, latitude)
            putExtra(EXTRA_LNG, longitude)
        })
        finish()
    }

    companion object {
        const val EXTRA_LAT = "extra_lat"
        const val EXTRA_LNG = "extra_lng"
    }
}