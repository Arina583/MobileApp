package com.example.forestRoute.api

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.example.forestRoute.R
import kotlin.math.roundToInt


data class PinStyle(val color: Int, val iconRes: Int)

object PinStyles {

     fun styleFor(typeId: Long): PinStyle = when (typeId) {
        1L -> PinStyle(0xFF434B1B.toInt(), R.drawable.trash)              // Мусор — тёмно-оливковый
        2L -> PinStyle(0xFF834D18.toInt(), R.drawable.fauna)              // Животные — коричневый
        3L -> PinStyle(0xFF44944A.toInt(), R.drawable.forest_outlined)    // Деревья — зелёный
        4L -> PinStyle(0xFF008CF0.toInt(), R.drawable.water_outlined)     // Вода — голубой
        5L -> PinStyle(0xFFA5A5A5.toInt(), R.drawable.landslide_outlined) // Камнепад — серый
        6L -> PinStyle(0xFFFF6800.toInt(), R.drawable.warning)            // Пожар — оранжевый
        7L -> PinStyle(
            0xFFFF2400.toInt(),
            R.drawable.ic_hazard
        )          // Опасный участок — красный
        else -> PinStyle(0xFFFF2400.toInt(), R.drawable.ic_hazard)
    }

    /** Затемняет цвет: 1.0 — без изменений, 0.7 — на 30% темнее. */
    fun darkenColor(color: Int, factor: Float): Int = Color.rgb(
        (Color.red(color) * factor).toInt(),
        (Color.green(color) * factor).toInt(),
        (Color.blue(color) * factor).toInt()
    )

    fun markerIcon(context: Context, typeId: Long): Drawable {
        val style = styleFor(typeId)
        val density = context.resources.displayMetrics.density

        val pinW = (32f * density).roundToInt()
        val pinH = (48f * density).roundToInt()
        val glyphSize = (15f * density).roundToInt()

        val fill = ContextCompat.getDrawable(context, R.drawable.pin_fill)!!.mutate()
        DrawableCompat.setTint(fill, style.color)

        val icon = ContextCompat.getDrawable(context, style.iconRes)!!.mutate()
        DrawableCompat.setTint(icon, Color.WHITE)

        val outline = ContextCompat.getDrawable(context, R.drawable.pin_outline)!!.mutate()
        DrawableCompat.setTint(outline, darkenColor(style.color, 0.72f)) // ← это было пропущено

        val layers = LayerDrawable(arrayOf(fill, icon, outline))

        layers.setLayerSize(0, pinW, pinH)
        layers.setLayerGravity(0, Gravity.CENTER)
        layers.setLayerSize(2, pinW, pinH)
        layers.setLayerGravity(2, Gravity.CENTER)

        // Глиф 15dp, центр круга капли на y = 21.5 → верх глифа на 14dp
        layers.setLayerSize(1, glyphSize, glyphSize)
        layers.setLayerGravity(1, Gravity.CENTER_HORIZONTAL or Gravity.TOP)
        layers.setLayerInsetTop(1, (14f * density).roundToInt())

        return layers
    }
}