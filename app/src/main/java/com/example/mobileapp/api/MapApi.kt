package com.example.mobileapp.api

import android.content.Context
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
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }

            // опасность без id не открывает панель — маркер не создаём
            hazard.id?.let { id ->
                marker.setOnMarkerClickListener { _, _ ->
                    onHazardClick?.invoke(id)
                    true
                }
            } ?: return@mapNotNull null

            mapView.overlays.add(marker)
            marker
        }

        hazardMarkers = newMarkers
        mapView.invalidate()
    }
}
