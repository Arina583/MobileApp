package com.example.forestRoute.logic

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.forestRoute.R
import com.example.forestRoute.activity.HelpActivity
import com.example.forestRoute.activity.MapPickerActivity
import com.example.forestRoute.data.DangerTypeRepository
import com.example.forestRoute.data.Geo
import com.example.forestRoute.data.HazardRepository
import com.example.forestRoute.data.SyncManager
import com.example.forestRoute.models.DangerType
import com.example.forestRoute.models.Hazard
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import java.io.File
import java.util.Locale

class Hazard(private val activity: AppCompatActivity) {

    // id выбранного типа опасности
    var selectedHazardId: Int? = null
        private set

    // широта выбранной точки на карте
    var selectedLat: Double? = null
    // долгота выбранной точки на карте
    var selectedLng: Double? = null

    var selectedUuid: String? = null

    // Репозиторий на SQLite: создаём один раз на жизнь экрана
    private val hazardRepository = HazardRepository(activity)

    //список кнопок (id) типов опасности
    private val hazardButtons = listOf(
        R.id.btnHazardGarbage,
        R.id.btnHazardAnimals,
        R.id.btnHazardTrees,
        R.id.btnHazardWater,
        R.id.btnHazardRocks,
        R.id.btnHazardFire,
        R.id.btnHazardArea
    )

    //Лаунчер экрана выбора точки на карте
    //При успехе - сохранение координат и показ их на экране
    private val mapPickerLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val lat = result.data?.getDoubleExtra(MapPickerActivity.EXTRA_LAT, 0.0)
            val lng = result.data?.getDoubleExtra(MapPickerActivity.EXTRA_LNG, 0.0)
            if (lat != null && lng != null) {
                selectedLat = lat
                selectedLng = lng
                showCoordinates(lat, lng)
            }
        }
    }

    //обработчики кнопок
    init {
        hazardButtons.forEach { id ->
            activity.findViewById<MaterialButton>(id).setOnClickListener { selectedHazard(id) }
        }

        activity.findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            backMap()
        }

        activity.findViewById<View>(R.id.btnPickOnMap).setOnClickListener {
            mapPickerLauncher.launch(Intent(activity, MapPickerActivity::class.java))
        }

        // Обработка отправки
        activity.findViewById<View>(R.id.btnSubmit).setOnClickListener { submit() }

        activity.findViewById<View>(R.id.btnOpenImg).setOnClickListener { openGallery() }

        activity.findViewById<View>(R.id.btnRemovePhoto).setOnClickListener { clearPhoto() }

    }

    //сохранение отметки об опасности
    private fun submit() {
        Log.w("Hazard", ">>> submit() вызван")   // контрольная точка (для проверки)
        val hazard = buildHazard()
        Log.w("Hazard", ">>> buildHazard = ${hazard != null}") // (для проверки)
        if (hazard == null) {
            when {
                selectedHazardId == null -> Toast.makeText(activity, "Выберите тип опасности", Toast.LENGTH_SHORT).show()
                selectedLat == null || selectedLng == null -> Toast.makeText(activity, "Выберите место на карте", Toast.LENGTH_SHORT).show()
            }
            return
        }

        hazardRepository.add(hazard)
        Toast.makeText(activity, "Отметка сохранена", Toast.LENGTH_SHORT).show()
        resetForm()
        SyncManager.getInstance(activity).syncNow()
    }

    //сбор модели Hazard из состояния формы
    private fun buildHazard(): Hazard? {
        val typeId = selectedHazardId ?: return null

        val lat = selectedLat ?: return null
        val lng = selectedLng ?: return null

        val description = activity.findViewById<TextInputEditText>(R.id.etDescription)
            .text?.toString()?.trim()?.ifEmpty { null }

        val uuid = selectedUuid ?: java.util.UUID.randomUUID().toString()

        return Hazard(
            areaId = 1L,
            dangerTypeId = typeFor(typeId).id ?: 0L,
            severity = DangerTypeRepository.defaultSeverityFor(typeFor(typeId)),
            location = Geo.point(latitude = lat, longitude = lng),
            description = description,
            photoUrl = selectedPhotoPath,
            uuid = uuid
        )
    }

    //Сопоставление id кнопки типу опасности из DangerTypeRepository
    private fun typeFor(buttonId: Int): DangerType = when (buttonId) {
        R.id.btnHazardGarbage -> DangerTypeRepository.GARBAGE
        R.id.btnHazardAnimals -> DangerTypeRepository.ANIMALS
        R.id.btnHazardTrees -> DangerTypeRepository.TREES
        R.id.btnHazardWater -> DangerTypeRepository.WATER
        R.id.btnHazardRocks -> DangerTypeRepository.ROCKS
        R.id.btnHazardFire -> DangerTypeRepository.FIRE
        R.id.btnHazardArea -> DangerTypeRepository.AREA
        else -> error("Неизвестная кнопка типа: $buttonId")
    }

    //Обработка нажатия кнопки типа опасности
    private fun selectedHazard(id: Int) {
        hazardButtons.forEach { activity.findViewById<MaterialButton>(it).isSelected = false }
        activity.findViewById<MaterialButton>(id).isSelected = true
        selectedHazardId = id
    }

    //Показ выбранной точки с координатами
    private fun showCoordinates(lat: Double, lng: Double) {
        val tv = activity.findViewById<TextView>(R.id.tvCoordinates)
        tv.text = String.format(Locale.US, "Выбранная точка: %.6f, %.6f", lat, lng)
        tv.visibility = View.VISIBLE
    }

    //сброс формы в исходное состояние
    //снимаем выделение с кнопок типа, очищается форма
    private fun resetForm() {
        hazardButtons.forEach { activity.findViewById<MaterialButton>(it).isSelected = false }
        selectedHazardId = null
        selectedLat = null
        selectedLng = null
        activity.findViewById<TextInputEditText>(R.id.etDescription).setText("")
        activity.findViewById<TextView>(R.id.tvCoordinates).visibility = View.GONE

        detachPhoto()
        activity.finish()

    }

    // в классе Hazard

    var selectedPhotoPath: String? = null
        private set

    private val photoPickerLauncher = activity.registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedPhotoPath = copyPhotoToInternal(activity, uri)
            selectedPhotoPath?.let { showPhotoPreview(it) }
        }
    }

    private fun openGallery() {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    /** Копируем выбранное фото в internal storage: content-URI из галереи
     *  перестаёт существовать после перезапуска процесса, хранить его нельзя. */
    private fun copyPhotoToInternal(context: Context, uri: Uri): String? = try {
        val dir = File(context.filesDir, "hazard_photos").apply { mkdirs() }
        val file = File(dir, "hazard_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        file.absolutePath
    } catch (e: Exception) {
        Log.e("Hazard", "Не удалось сохранить фото", e)
        Toast.makeText(context, "Не удалось сохранить фото", Toast.LENGTH_SHORT).show()
        null
    }

    private fun showPhotoPreview(path: String) {
        activity.findViewById<ImageView>(R.id.ivPhotoPreview).setImageBitmap(
            BitmapFactory.decodeFile(path)
        )
        activity.findViewById<View>(R.id.photoPreviewRow).visibility = View.VISIBLE
    }

    /** Пользователь убрал фото — файл больше не нужен. */
    private fun clearPhoto() {
        selectedPhotoPath?.let { File(it).delete() }
        selectedPhotoPath = null
        activity.findViewById<View>(R.id.photoPreviewRow).visibility = View.GONE
    }

    /** Форма очищается после успешной отправки — фото уже сохранено в базе,
     *  файл остаётся на диске как источник для карточки. */
    private fun detachPhoto() {
        selectedPhotoPath = null
        activity.findViewById<View>(R.id.photoPreviewRow).visibility = View.GONE
    }

    //закрытие активности
    private fun backMap() {
        activity.finish()
    }
}
