package com.example.forestRoute

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.animation.doOnStart
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.example.forestRoute.activity.HelpActivity
import com.example.forestRoute.api.MapApi
import com.example.forestRoute.api.OfflineMapManager
import com.example.forestRoute.data.DangerTypeRepository
import com.example.forestRoute.data.HazardRepository
import com.example.forestRoute.data.Severity
import com.example.forestRoute.data.SyncManager
import com.example.forestRoute.ui.Menu
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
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

    private lateinit var etSearch: android.widget.EditText

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var offlineWarningShown = false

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

        etSearch = findViewById(R.id.etSearch)
        val btnClear = findViewById<ImageButton>(R.id.btnClearSearch)

        //Кнопка для вызова справки
        findViewById<ImageButton>(R.id.btnHelp).setOnClickListener {
            startActivity(Intent(this, HelpActivity::class.java))
        }

        // крестик появляется, только когда в поле есть текст
        etSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                btnClear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        btnClear.setOnClickListener {
            etSearch.setText("")
            hideKeyboard()
        }

        // поиск запускается кнопкой «поиск» на клавиатуре
        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                searchPlace()
                true
            } else false
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.searchBar)) { view, insets ->
            val statusBar = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            view.updatePadding(top = statusBar + 12)
            insets
        }

        // Ключевое звено: колбэк от маркера до панели
        mapApi.onHazardClick = { hazardId ->
            runOnUiThread { showDetailPanel(hazardId) }
        }

        SyncManager.getInstance(this).syncNow(
            onSuccess = { },
            onError = { showServerUnavailableDialog() }
        )

        checkOfflineMap()
        registerNetworkWatcher()
        handleNetworkChange() // на случай, если приложение запустилось уже без сети
    }

    private fun searchPlace() {
        val query = etSearch.text?.toString()?.trim() ?: return
        if (query.isEmpty()) return
        hideKeyboard()

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    // Nominatim требует вежливый User-Agent с названием приложения
                    val url = "https://nominatim.openstreetmap.org/search" +
                            "?q=${java.net.URLEncoder.encode(query, "UTF-8")}" +
                            "&format=json&limit=1&accept-language=ru"
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    conn.setRequestProperty("User-Agent", packageName)
                    conn.inputStream.bufferedReader().use { it.readText() }
                } catch (e: Exception) {
                    null
                }
            }

            val arr = result?.let { runCatching { org.json.JSONArray(it) }.getOrNull() }
            if (arr == null || arr.length() == 0) {
                Toast.makeText(this@MainActivity, "Место не найдено", Toast.LENGTH_SHORT).show()
                etSearch.requestFocus()
                return@launch
            }

            val item = arr.getJSONObject(0)
            val lat = item.getString("lat").toDouble()
            val lon = item.getString("lon").toDouble()
            val name = item.optString("display_name", query)

            // Перелетаем к месту
            mapView.controller.animateTo(GeoPoint(lat, lon))
            if (mapView.zoomLevelDouble < 14) {
                mapView.controller.setZoom(15.0)
            }

            // Закрываем панель деталей, если она была открыта, и убираем клавиатуру
            hideDetailPanel()
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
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
        Log.d("MainActivity", "photo_url из базы: '$photoUrl'")
        if (photoUrl.isNullOrBlank()) {
            ivPhoto.setImageResource(R.drawable.ic_image_gallery)
            ivPhoto.tag = null
            return
        }
        ivPhoto.setImageResource(R.drawable.ic_image_gallery)
        ivPhoto.tag = photoUrl

        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    when {
                        photoUrl.startsWith("http") ->
                            (URL(photoUrl).openConnection() as HttpURLConnection).let { conn ->
                                conn.connectTimeout = 5000
                                conn.readTimeout = 5000
                                conn.inputStream.use { BitmapFactory.decodeStream(it) }
                            }
                        else -> java.io.File(photoUrl).takeIf { it.exists() }
                            ?.let { BitmapFactory.decodeFile(it.absolutePath) }
                    }
                } catch (e: Exception) {
                    Log.e("MainActivity", "Не удалось загрузить фото: $photoUrl", e)
                    null
                }
            }
            if (bitmap != null && ivPhoto.tag == photoUrl) {
                ivPhoto.setImageBitmap(bitmap)
            }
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

    private fun checkOfflineMap() {
        lifecycleScope.launch {
            val update = withContext(Dispatchers.IO) {
                OfflineMapManager.checkForUpdate(this@MainActivity)
            } ?: return@launch // карта актуальна или сервера нет — ничего не показываем

            Toast.makeText(
                this@MainActivity,
                "Доступна офлайн-карта области (≈${update.second / 1024 / 1024} МБ)",
                Toast.LENGTH_LONG
            ).show()
            // Здесь позже будет карточка с кнопкой «Скачать», пока качаем сразу:
            startMapDownload(update.first, update.second)
        }
    }

    private fun startMapDownload(version: String, size: Long) {
        lifecycleScope.launch {
            val ok = OfflineMapManager.download(this@MainActivity, version, size) { loaded, total ->
                // для проверки хватит лога; в карточке здесь будет прогресс-бар
                Log.d("OfflineMap", "Карта: ${loaded * 100 / total}%")
            }
            if (ok) {
                Toast.makeText(
                    this@MainActivity,
                    "Офлайн-карта скачана. Она включится автоматически, когда пропадёт интернет",
                    Toast.LENGTH_LONG
                ).show()
                // Если сеть в этот момент уже пропала — переключимся сами:
                handleNetworkChange()
            }
        }
    }

    private fun registerNetworkWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runOnUiThread { handleNetworkChange() }
            }
            override fun onLost(network: Network) {
                runOnUiThread { handleNetworkChange() }
            }
        }
        cm.registerNetworkCallback(request, networkCallback!!)
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun handleNetworkChange() {
        if (isOnline()) {
            mapApi.applyOnlineSource(mapView)
        } else if (OfflineMapManager.currentMap(this) != null) {
            mapApi.applyOfflineSource(mapView)
            if (!offlineWarningShown) {
                offlineWarningShown = true
                showOfflineMapWarning()
            }
        } else {
            Toast.makeText(
                this,
                "Нет сети. Офлайн-карта ещё не скачана — карта недоступна",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showOfflineMapWarning() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Нет интернета")
            .setMessage(
                "Включена офлайн-карта области. Она соответствует версии на момент " +
                        "последнего скачивания и может отличаться от актуальной: новые дороги, " +
                        "вырубки и тропы на ней могли не появиться."
            )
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
        networkCallback?.let {
            getSystemService(Context.CONNECTIVITY_SERVICE)
                .let { it as ConnectivityManager }
                .unregisterNetworkCallback(it)
        }
        mapView.onDetach() // Освобождаем ресурсы
    }
}