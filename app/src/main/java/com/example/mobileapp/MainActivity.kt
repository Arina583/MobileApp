package com.example.mobileapp

import android.animation.ValueAnimator
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.animation.doOnStart
import androidx.lifecycle.lifecycleScope
import com.example.mobileapp.api.MapApi
import com.example.mobileapp.data.DangerTypeRepository
import com.example.mobileapp.data.HazardRepository
import com.example.mobileapp.data.Severity
import com.example.mobileapp.data.SyncManager
import com.example.mobileapp.ui.Menu
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.views.MapView
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var mapView: MapView
    private lateinit var mapApi: MapApi

    private lateinit var menu: Menu

    private lateinit var hazardRepository: HazardRepository

    private lateinit var detailContainer: View
    private lateinit var ivPhoto: ImageView
    private lateinit var tvType: TextView
    private lateinit var tvDescription: TextView
    private lateinit var tvCoords: TextView
    private lateinit var tvSeverity: TextView
    private lateinit var tvReported: TextView
    private var detailAnimator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)



        mapView = findViewById(R.id.mapView2)
        mapApi = MapApi(this)             // контекст передаём
        mapApi.setupMap(mapView)
        mapApi.showHazards(mapView)       // опасные участки

        menu = Menu(this)

        hazardRepository = HazardRepository(this)

        // Вьюхи панели лежат внутри <include> — ищем через вьюху панели
        detailContainer = findViewById(R.id.detailPanelContainer)
        val panel = findViewById<View>(R.id.hazardDetailPanel)
        ivPhoto = panel.findViewById(R.id.ivHazardPhoto)
        tvType = panel.findViewById(R.id.tvDetailType)
        tvDescription = panel.findViewById(R.id.tvDetailDescription)
        tvCoords = panel.findViewById(R.id.tvDetailCoords)
        tvSeverity = panel.findViewById(R.id.tvSeverity)
        tvReported = panel.findViewById(R.id.tvReported)
        panel.findViewById<ImageButton>(R.id.btnCloseDetail).setOnClickListener {
            hideDetailPanel()
        }

        // Ключевое звено: колбэк от маркера до панели
        mapApi.onHazardClick = { hazardId ->
            runOnUiThread { showDetailPanel(hazardId) }
        }

        SyncManager.getInstance(this).syncNow(
            onSuccess = { },
            onError = { showServerUnavailableDialog() }
        )
    }

    private fun showDetailPanel(hazardId: Long) {
        val hazard = hazardRepository.getById(hazardId) ?: return

        val point = hazard.location as? org.locationtech.jts.geom.Point
        tvType.text = DangerTypeRepository.nameFor(hazard.dangerTypeId)
        tvDescription.text = hazard.description ?: "Описание не указано"
        if (point != null) {
            tvCoords.text = String.format(
                Locale.US, "%.6f, %.6f", point.coordinate.y, point.coordinate.x
            )
        }

        val label = when (hazard.severity) {
            Severity.LOW -> "Низкая"
            Severity.MEDIUM -> "Средняя"
            else -> "Высокая"
        }
        tvSeverity.text = label
        tvSeverity.setBackgroundResource(
            when (hazard.severity) {
                Severity.LOW -> R.drawable.bg_severity_chip_green
                Severity.MEDIUM -> R.drawable.bg_severity_chip_orange
                else -> R.drawable.bg_severity_chip_red
            }
        )


        hazard.reportedAt?.let {
            val fmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
            tvReported.text = "Отмечено: ${fmt.format(it)}"
            tvReported.visibility = View.VISIBLE
        } ?: run { tvReported.visibility = View.GONE }

        loadHazardPhoto(hazard.photoUrl)
        animatePanel(true)
    }

    private fun loadHazardPhoto(photoUrl: String?) {
        if (photoUrl.isNullOrBlank()) {
            ivPhoto.setImageResource(R.drawable.ic_image_gallery) // фото нет — иконка
            return
        }
        ivPhoto.setImageResource(R.drawable.ic_image_gallery) // пока качается — тоже иконка

        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    val connection = URL(photoUrl).openConnection() as HttpURLConnection
                    connection.connectTimeout = 5000
                    connection.readTimeout = 5000
                    connection.inputStream.use { BitmapFactory.decodeStream(it) }
                } catch (e: Exception) {
                    null // нет сети или битая ссылка — останется заглушка
                }
            }
            if (bitmap != null) ivPhoto.setImageBitmap(bitmap)
        }
    }

    private fun animatePanel(show: Boolean) {
        detailContainer.post { // ждём раскладку, чтобы width был реальным
            detailAnimator?.cancel()
            val targetX = if (show) 0f else detailContainer.width.toFloat() + 100f
            detailAnimator = ValueAnimator.ofFloat(detailContainer.translationX, targetX).apply {
                duration = 340
                interpolator = DecelerateInterpolator(1.8f)
                addUpdateListener { detailContainer.translationX = it.animatedValue as Float }
                doOnStart { if (show) detailContainer.visibility = View.VISIBLE }
                doOnEnd { if (!show) detailContainer.visibility = View.INVISIBLE }
            }
            detailAnimator?.start()
        }
    }

    private fun hideDetailPanel() = animatePanel(false)

    private fun showServerUnavailableDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Нет связи с сервером")
            .setMessage("Сервер временно недоступен, данные могут быть не актуальными.")
            .setPositiveButton("Понятно", null)
            .show()
    }


    override fun onResume() {
        super.onResume()
        mapView.onResume()
        mapApi.showHazards(mapView)

        SyncManager.getInstance(this).syncNow {
            runOnUiThread { mapApi.showHazards(mapView) }
        }
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        mapView.onDetach() // Освобождаем ресурсы
    }
}