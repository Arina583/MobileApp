package com.example.forestRoute.logic

import android.util.Log

/** Опасность, попавшая в коридор маршрута. */
data class HazardOnRoute(val hazardId: Long,
                         val dangerTypeId: Long,
                         val distanceM: Double)

/** Итог: индекс выбранного варианта + предупреждения. */
data class RouteDecision(
    val chosenIndex: Int,          // какой вариант выбран (индекс в списке вариантов)
    val fallback: Boolean,         // все заблокированы — выбран «наименее плохой»
    val animalWarning: String?,     // текст про животных на выбранном маршруте
    val hazards: List<HazardOnRoute> = emptyList()  // все опасности выбранного варианта
)

class RouteSafetyPlanner {

    companion object {
        private const val CORRIDOR_M = 40.0    // полуширина коридора вдоль линии
        private const val TAG = "RoutePlanner"
    }

    /**
     * routes — варианты (полилинии из пар lat/lng),
     * hazards — опасности: (lat, lng, dangerTypeId, radius).
     * isAnimal — классификатор типа: животные → предупреждение, остальное → блокировка.
     */
    fun plan(
        routes: List<List<Pair<Double, Double>>>,
        hazards: List<Triple<Pair<Double, Double>, Double, Long>>, // (координаты, радиус, тип)
        isAnimal: (Long) -> Boolean
    ): RouteDecision? {
        if (routes.isEmpty()) return null

        val options = routes.map { pts ->
            val found = hazardsOnRoute(pts, hazards)
            found.partition { isAnimal(it.dangerTypeId) }
        }

        // 1. Лучший из неблокированных — самый короткий
        val cleanIdx = options.withIndex()
            .filter { it.value.second.isEmpty() }
            .minByOrNull { lengthOf(routes[it.index]) }?.index

        val chosenIndex: Int
        val fallback: Boolean
        if (cleanIdx != null) {
            chosenIndex = cleanIdx; fallback = false
        } else {
            // 2. Всё перекрыто — минимум блокирующих, при равенстве — самый дальний и короткий
            chosenIndex = options.indices.minWithOrNull(
                compareBy(
                    { options[it].second.size },                       // меньше блокирующих опасностей
                    { options[it].second.minOfOrNull { h -> h.distanceM } ?: Double.MAX_VALUE }, // дальний блокер лучше
                    { lengthOf(routes[it]) }                           // при прочих равных — короче
                )
            ) ?: 0
            fallback = true
        }

        val animals = options[chosenIndex].first
        val animalWarning = if (animals.isNotEmpty())
            "Внимание: на маршруте отмечены дикие животные. Будьте осторожны."
        else null

        logDecision(options, chosenIndex, fallback)
        return RouteDecision(chosenIndex, fallback, animalWarning,
            options[chosenIndex].first + options[chosenIndex].second)
    }

    /** Опасности в коридоре полилинии: расстояние до каждого сегмента. */
    private fun hazardsOnRoute(
        pts: List<Pair<Double, Double>>,
        hazards: List<Triple<Pair<Double, Double>, Double, Long>>
    ): List<HazardOnRoute> {
        val result = mutableListOf<HazardOnRoute>()
        if (pts.size < 2) return result

        for ((pos, radius, typeId) in hazards) {
            var best = Double.MAX_VALUE
            for (i in 0 until pts.size - 1) {
                val d = pointToSegmentMeters(
                    pos.first, pos.second,
                    pts[i].first, pts[i].second,
                    pts[i + 1].first, pts[i + 1].second)
                if (d < best) best = d
            }
            val threshold = maxOf(CORRIDOR_M, radius)
            if (best <= threshold) result += HazardOnRoute(-1L, typeId, best)
        }
        return result.sortedBy { it.distanceM }
    }

    private fun lengthOf(pts: List<Pair<Double, Double>>): Double {
        var sum = 0.0
        for (i in 0 until pts.size - 1) {
            sum += RouteBuilder.haversine(pts[i].first, pts[i].second,
                pts[i + 1].first, pts[i + 1].second)
        }
        return sum
    }

    private fun pointToSegmentMeters(
        py: Double, px: Double, ay: Double, ax: Double, by: Double, bx: Double
    ): Double {
        val kx = 111_320.0 * Math.cos(Math.toRadians(py))
        val ky = 110_540.0
        val vy = (by - ay) * ky; val vx = (bx - ax) * kx
        val wy = (py - ay) * ky; val wx = (px - ax) * kx
        val lenSq = vy * vy + vx * vx
        val t = if (lenSq == 0.0) 0.0
        else ((wy * vy + wx * vx) / lenSq).coerceIn(0.0, 1.0)
        val dy = wy - t * vy; val dx = wx - t * vx
        return Math.sqrt(dy * dy + dx * dx)
    }

    private fun logDecision(options: List<Pair<List<HazardOnRoute>, List<HazardOnRoute>>>,
                            chosenIndex: Int, fallback: Boolean) {
        val sb = StringBuilder("=== Маршруты ===\n")
        options.forEachIndexed { i, (animals, blocked) ->
            sb.append("Вариант ${i + 1}: животных=${animals.size}, блокирующих=${blocked.size}")
            if (i == chosenIndex) sb.append("  ← ВЫБРАН")
        }
        if (fallback) sb.append("\nВсе варианты перекрыты — выбран наименее опасный")
        Log.i(TAG, sb.toString())
    }
}
