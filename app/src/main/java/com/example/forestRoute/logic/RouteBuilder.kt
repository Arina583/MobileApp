package com.example.forestRoute.logic

import android.util.Log
import com.example.forestRoute.data.RouteResult
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object RouteBuilder {

    /** Порог: ближе — точка считается стоящей на дороге (сплошная линия),
     *  дальше — вне сети (пунктирный хвост). */
    private const val ON_ROAD_THRESHOLD_M = 30.0

    private const val VARIANT_COUNT = 3
    private const val PENALTY_FACTOR = 2.5f

    /** Проекция точки на ребро графа. */
    private data class EdgeProjection(
        val edgeIndex: Int,
        val u: Int,          // начало ребра
        val v: Int,          // конец ребра
        val t: Float,        // 0..1 — положение проекции вдоль ребра от u к v
        val lat: Double,     // координаты проекции
        val lon: Double,
        val distMeters: Double // расстояние от исходной точки до проекции
    )

    fun buildRoute(graph: TrailGraph, mode: Int,
                   startLat: Double, startLon: Double,
                   endLat: Double, endLon: Double): RouteResult? =
        buildRouteVariants(graph, mode, startLat, startLon, endLat, endLon).firstOrNull()

    /**
     * Строит маршрут между двумя координатами по графу.
     * Точки проецируются на ближайшие рёбра: если пользователь стоит на дороге,
     * маршрут начинается прямо с его точки; если в стороне — рисуется пунктирный хвост.
     */
    /**
     * До VARIANT_COUNT маршрутов: первый — оптимальный,
     * следующие — с нарастающим штрафом на рёбра предыдущих.
     */
    fun buildRouteVariants(
        graph: TrailGraph,
        mode: Int,
        startLat: Double, startLon: Double,
        endLat: Double, endLon: Double
    ): List<RouteResult> {
        val projS = nearestEdge(graph, mode, startLat, startLon) ?: return emptyList()
        val projE = nearestEdge(graph, mode, endLat, endLon) ?: return emptyList()

        val variants = ArrayList<RouteResult>(VARIANT_COUNT)
        val penalties = HashMap<Int, Float>()

        repeat(VARIANT_COUNT) {
            val route = AStar.findRoute(
                graph, mode,
                // выбор легального узла входа/выхода — как раньше
                pickStartNode(graph, mode, projS),
                pickEndNode(graph, mode, projE),
                penalties
            ) ?: return@repeat

            val variant = assembleResult(graph, mode, projS, projE, route,
                startLat, startLon, endLat, endLon)

            // Дубликат (A* вернулся на тот же путь) — не добавляем, но рёбра уже оштрафованы
            val sameAsExisting = variants.any { v ->
                kotlin.math.abs(v.distanceMeters - variant.distanceMeters) < 1f &&
                        v.points.size == variant.points.size
            }
            if (!sameAsExisting) variants += variant

            // Штрафуем рёбра пройденного маршрута для следующего прогона
            route.edges.forEach { edge ->
                penalties[edge] = (penalties[edge] ?: 1f) * PENALTY_FACTOR
            }
        }

        Log.d("RouteBuilder", "Вариантов: ${variants.size}, длины: " +
                variants.joinToString { "${"%.0f".format(it.distanceMeters)} м" })
        return variants
    }

    private fun pickStartNode(graph: TrailGraph, mode: Int, p: EdgeProjection): Int {
        val rev = hasReverse(graph, mode, p.u, p.v)
        return if (p.t <= 0.5f) (if (rev) p.u else p.v) else p.v
    }

    private fun pickEndNode(graph: TrailGraph, mode: Int, p: EdgeProjection): Int {
        val rev = hasReverse(graph, mode, p.u, p.v)
        return if (p.t <= 0.5f) p.u else (if (rev) p.v else p.u)
    }

    private fun assembleResult(
        graph: TrailGraph,
        mode: Int,
        projS: EdgeProjection,
        projE: EdgeProjection,
        route: AStar.Route,
        startLat: Double, startLon: Double,
        endLat: Double, endLon: Double
    ): RouteResult {
        // Доли рёбер проекций для честного времени
        val startShare = if (projS.t <= 0.5f) projS.t else 1f - projS.t
        val endShare = if (projE.t <= 0.5f) projE.t else 1f - projE.t
        val totalSeconds = route.seconds +
                startShare * graph.weight(mode, projS.edgeIndex) +
                endShare * graph.weight(mode, projE.edgeIndex)

        val graphPoints = ArrayList<Pair<Double, Double>>(route.nodes.size + 2)
        graphPoints.add(projS.lat to projS.lon)
        for (idx in route.nodes) {
            graphPoints.add(graph.lat[idx].toDouble() to graph.lon[idx].toDouble())
        }
        graphPoints.add(projE.lat to projE.lon)

        val startTail = haversine(startLat, startLon, projS.lat, projS.lon)
        val endTail = haversine(endLat, endLon, projE.lat, projE.lon)

        val fullPoints = ArrayList<Pair<Double, Double>>(graphPoints.size + 2)
        fullPoints.add(startLat to startLon)
        fullPoints.addAll(graphPoints)
        fullPoints.add(endLat to endLon)

        var meters = 0.0
        for (k in 1 until fullPoints.size) {
            meters += haversine(fullPoints[k - 1].first, fullPoints[k - 1].second,
                fullPoints[k].first, fullPoints[k].second)
        }

        return RouteResult(
            distanceMeters = meters.toFloat(),
            points = fullPoints,
            startTailMeters = if (startTail > ON_ROAD_THRESHOLD_M) startTail.toFloat() else 0f,
            endTailMeters = if (endTail > ON_ROAD_THRESHOLD_M) endTail.toFloat() else 0f,
            routeEdges = route.edges
        )
    }

    /**
     * Ближайшее ребро режима к точке: перебор рёбер с проекцией на отрезок
     * в сплюснутых координатах (долгота сжата на cos широты).
     */
    private fun nearestEdge(graph: TrailGraph, mode: Int, lat: Double, lon: Double): EdgeProjection? {
        val latF = lat.toFloat()
        val lonF = lon.toFloat()
        val cosLat = cos(Math.toRadians(lat)).toFloat()

        var best: EdgeProjection? = null
        var bestD = Float.MAX_VALUE

        for (node in 0 until graph.nodeCount) {
            val ax = graph.lon[node] * cosLat
            val ay = graph.lat[node]
            for (i in graph.neighborsOf(mode, node)) {
                val v = graph.target(mode, i)
                val bx = graph.lon[v] * cosLat
                val by = graph.lat[v]

                val abx = bx - ax
                val aby = by - ay
                val len2 = abx * abx + aby * aby
                if (len2 <= 0f) continue

                val px = lonF * cosLat
                val py = latF
                var t = ((px - ax) * abx + (py - ay) * aby) / len2
                t = t.coerceIn(0f, 1f)

                val cx = ax + t * abx
                val cy = ay + t * aby
                val dx = px - cx
                val dy = py - cy
                val d2 = dx * dx + dy * dy

                if (d2 < bestD) {
                    bestD = d2
                    // расстояние пересчитываем честно, гаверсинусом
                    val projLat = cy.toDouble()
                    val projLon = (cx / cosLat).toDouble()
                    best = EdgeProjection(
                        edgeIndex = i,
                        u = node,
                        v = v,
                        t = t,
                        lat = projLat,
                        lon = projLon,
                        distMeters = haversine(lat, lon, projLat, projLon)
                    )
                }
            }
        }
        return best
    }

    /** Существует ли обратное ребро v->u (то есть можно ли двигаться против ребра u->v). */
    private fun hasReverse(graph: TrailGraph, mode: Int, u: Int, v: Int): Boolean {
        for (i in graph.neighborsOf(mode, v)) {
            if (graph.target(mode, i) == u) return true
        }
        return false
    }

    fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }
}