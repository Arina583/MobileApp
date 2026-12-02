package com.example.mobileapp.data

import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import com.example.mobileapp.R
import com.example.mobileapp.models.DangerType

object DangerTypeRepository {

    val GARBAGE = DangerType(id = 1L, name = "Мусор")
    val ANIMALS = DangerType(id = 2L, name = "Дикие животные")
    val TREES = DangerType(id = 3L, name = "Поваленные деревья")
    val WATER = DangerType(id = 4L, name = "Продавины с водой")
    val ROCKS = DangerType(id = 5L, name = "Камнепад")
    val FIRE = DangerType(id = 6L, name = "Риск пожара")
    val AREA = DangerType(id = 7L, name = "Опасный участок")

    /** Уровень опасности по умолчанию для каждого типа. */
    fun defaultSeverityFor(type: DangerType): Int = when (type) {
        FIRE -> Severity.HIGH      // огонь — всегда высокий
        ANIMALS -> Severity.HIGH   // дикие животные — высокий
        WATER -> Severity.MEDIUM   // вода — средний
        ROCKS -> Severity.MEDIUM   // камнепад — средний
        TREES -> Severity.LOW      // поваленные деревья — низкий
        GARBAGE -> Severity.LOW    // мусор — низкий
        AREA -> Severity.MEDIUM    // опасный участок — средний
        else -> Severity.MEDIUM
    }

    private val all = listOf(GARBAGE, ANIMALS, TREES, WATER, ROCKS, FIRE, AREA)

    fun getAll(): List<DangerType> = all

    fun byId(id: Long?): DangerType? = all.find { it.id == id }

    fun nameFor(id: Long?): String = byId(id)?.name ?: "Не указано"
}