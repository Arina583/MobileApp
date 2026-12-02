package com.example.mobileapp.api

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import com.example.mobileapp.R
import com.example.mobileapp.data.DangerTypeRepository
import com.example.mobileapp.data.HazardRepository
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker

class MapApi (private var context: Context) {

    private var hazardMarkers: List<Marker> = emptyList()

    private var hazardRepository = HazardRepository(context)

    var onHazardClick: ((Long) -> Unit)? = null

    fun setupMap(mapView: MapView) {
        mapView.setTileSource(TileSource())

        mapView.setMultiTouchControls(true)
        mapView.isTilesScaledToDpi = true

        val copyright = CopyrightOverlay(context).apply {
            setCopyrightNotice("© OpenStreetMap contributors, © CyclOSM")
        }

        mapView.overlays.add(copyright)

        val startPoint = GeoPoint(56.129057, 40.406635) // Владимир
        mapView.controller.setZoom(10.0)
        mapView.controller.setCenter(startPoint)
    }

    fun showHazards(mapView: MapView) {
        hazardMarkers.forEach { mapView.overlays.remove(it) }
        hazardMarkers = emptyList()

        val newMarkers = hazardRepository.getAll().mapNotNull { hazard ->
            val point = hazard.location as? org.locationtech.jts.geom.Point
                ?: return@mapNotNull null

            val marker = Marker(mapView).apply {
                position = GeoPoint(point.coordinate.y, point.coordinate.x)
                title = DangerTypeRepository.nameFor(hazard.dangerTypeId)
                snippet = hazard.description ?: ""

                // Новая иконка: капля под тип + белая иконка внутри
                icon = createMarkerIcon(context, hazard.dangerTypeId)

                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)

                hazard.id?.let { id ->
                    setOnMarkerClickListener { _, _ ->
                        onHazardClick?.invoke(id)
                        true
                    }
                } ?: return@mapNotNull null
            }

            mapView.overlays.add(marker)
            marker
        }

        hazardMarkers = newMarkers
        mapView.invalidate()
    }

    private fun iconForType(dangerTypeId: Long): Drawable? {
        val resId = when (dangerTypeId) {
            1L -> R.drawable.trash
            2L -> R.drawable.fauna
            3L -> R.drawable.forest_outlined
            4L -> R.drawable.water_outlined
            5L -> R.drawable.landslide_outlined
            6L -> R.drawable.warning
            7L -> R.drawable.ic_hazard
            else -> R.drawable.ic_hazard
        }
        return ContextCompat.getDrawable(context, resId)
    }
}
