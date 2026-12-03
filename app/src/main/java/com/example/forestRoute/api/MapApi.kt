package com.example.forestRoute.api

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import com.example.forestRoute.data.HazardRepository
import org.osmdroid.events.MapListener
import org.osmdroid.events.ZoomEvent
import org.osmdroid.mapsforge.MapsForgeTileProvider
import org.osmdroid.mapsforge.MapsForgeTileSource
import org.osmdroid.tileprovider.MapTileProviderBase
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import kotlin.math.roundToInt

class MapApi(private val context: Context) {

    private val hazardRepository = HazardRepository(context)
    var onHazardClick: ((Long) -> Unit)? = null

    /** Все маркеры опасностей — созданы, но на карту не добавлены. */
    private data class HazardMarker(val marker: Marker, val typeId: Long)
    private var allHazards: List<HazardMarker> = emptyList()

    /** Что сейчас фактически показано на карте. */
    private val displayed = mutableListOf<Marker>()

    private val density get() = context.resources.displayMetrics.density
    private val cellSizePx get() = (90 * density).roundToInt()

    /** Растровый провайдер, с которым карта настроена изначально. */
    private var rasterProvider: MapTileProviderBase? = null

    /** True, если сейчас активна офлайн-векторная карта. */
    private var offlineApplied = false

    fun setupMap(mapView: MapView) {
        // Запоминаем растровый провайдер — к нему вернёмся, когда сеть появится
        rasterProvider = mapView.tileProvider

        mapView.setTileSource(TileSource()) // по умолчанию — растровый режим

        mapView.setMultiTouchControls(true)
        mapView.isTilesScaledToDpi = true

        val copyright = CopyrightOverlay(context).apply {
            setCopyrightNotice("© OpenStreetMap contributors")
        }
        mapView.overlays.add(copyright)

        mapView.controller.setZoom(10.0)
        mapView.controller.setCenter(GeoPoint(56.129057, 40.406635))

        mapView.addMapListener(object : MapListener {
            override fun onScroll(event: org.osmdroid.events.ScrollEvent?) = false
            override fun onZoom(event: ZoomEvent?): Boolean {
                recluster(mapView)
                return false
            }
        })
    }

    fun applyOfflineSource(mapView: MapView) {
        if (offlineApplied) return // уже включена — не пересоздаём провайдер зря
        val mapFile = OfflineMapManager.currentMap(context) ?: return
        MapsForgeTileSource.createInstance(context.applicationContext as android.app.Application)
        val tileSource = MapsForgeTileSource.createFromFiles(
            arrayOf(mapFile), null, "rendertheme-v4"
        )
        mapView.setTileProvider(
            MapsForgeTileProvider(SimpleRegisterReceiver(context), tileSource, null)
        )
        offlineApplied = true
    }

    /** Возврат к растровой карте при появлении сети. */
    fun applyOnlineSource(mapView: MapView) {
        if (!offlineApplied) return
        rasterProvider?.let { mapView.setTileProvider(it) }
        offlineApplied = false
    }

    fun showHazards(mapView: MapView) {
        allHazards = hazardRepository.getAll().mapNotNull { hazard ->
            val point = hazard.location as? org.locationtech.jts.geom.Point
                ?: return@mapNotNull null

            val id = hazard.id ?: return@mapNotNull null
            val marker = Marker(mapView).apply {
                position = GeoPoint(point.coordinate.y, point.coordinate.x)
                title = com.example.forestRoute.data.DangerTypeRepository.nameFor(hazard.dangerTypeId)
                snippet = hazard.description ?: ""
                icon = PinStyles.markerIcon(context, hazard.dangerTypeId)
                setAnchor(Marker.ANCHOR_CENTER, 46f / 48f)
                setOnMarkerClickListener { _, _ ->
                    onHazardClick?.invoke(id)
                    true
                }
            }
            HazardMarker(marker, hazard.dangerTypeId)
        }
        recluster(mapView)
    }

    /** Сеточная кластеризация по-текущему зуму. */
    private fun recluster(mapView: MapView) {
        if (!mapView.isLaidOut) return // проекция готова только после первой разметки

        displayed.forEach { mapView.overlays.remove(it) }
        displayed.clear()

        val projection = mapView.projection
        val cell = cellSizePx

        val groups = allHazards.groupBy { hm ->
            val p = projection.toPixels(hm.marker.position, null)
            (p.x / cell) to (p.y / cell)
        }

        groups.values.forEach { group ->
            if (group.size == 1) {
                mapView.overlays.add(group[0].marker)
                displayed += group[0].marker
            } else {
                val centerLat = group.map { it.marker.position.latitude }.average()
                val centerLon = group.map { it.marker.position.longitude }.average()

                // Цвет кластера — по самому частому типу в группе
                val dominantType = group.groupingBy { it.typeId }
                    .eachCount().maxByOrNull { it.value }?.key ?: 7L
                val color = PinStyles.styleFor(dominantType).color

                val cluster = Marker(mapView).apply {
                    position = GeoPoint(centerLat, centerLon)
                    icon = clusterIcon(context, group.size)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    setOnMarkerClickListener { _, _ ->
                        val box = BoundingBox.fromGeoPoints(group.map { it.marker.position })
                        mapView.zoomToBoundingBox(box.increaseByScale(1.4f), false)
                        true
                    }
                }
                mapView.overlays.add(cluster)
                displayed += cluster
            }
        }

        mapView.invalidate()
    }

    /** Кружок с числом: цвет белый, тонкая зеленная обводка каёмка, зеленная цифра. */
    private fun clusterIcon(context: Context, count: Int): Drawable {
        val sizePx = (34f * density).roundToInt()
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = sizePx / 2f

        // Тонкая зелёная обводка
        val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
            color = 0xFF35693a.toInt() // тот же зелёный, что у пина «Деревья»
        }
        canvas.drawCircle(cx, cx, sizePx / 2f - outlinePaint.strokeWidth / 2f, outlinePaint)

        // Белая заливка
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawCircle(cx, cx, sizePx / 2f - outlinePaint.strokeWidth, fillPaint)

        // Цифра — тёмная, чтобы читалась на белом
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF35693a.toInt() // цифра тоже зелёная — цельный вид
            textSize = 13f * density
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val textY = cx - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(count.toString(), cx, textY, textPaint)

        return BitmapDrawable(context.resources, bitmap)
    }


    private fun darkenColor(color: Int, factor: Float): Int = Color.rgb(
        (Color.red(color) * factor).toInt(),
        (Color.green(color) * factor).toInt(),
        (Color.blue(color) * factor).toInt()
    )
}