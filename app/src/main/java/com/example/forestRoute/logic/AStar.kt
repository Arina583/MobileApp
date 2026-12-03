package com.example.forestRoute.logic

import java.util.PriorityQueue
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object AStar {

    private const val EARTH_R = 6371000.0

    /** Результат: время, путь по узлам, путь по индексам рёбер. */
    data class Route(val seconds: Float, val nodes: IntArray, val edges: IntArray)

    /** edgePenalty — «индекс ребра → множитель веса»: рёбра из карты становятся дороже. */
    fun findRoute(
        graph: TrailGraph,
        mode: Int,
        start: Int,
        goal: Int,
        edgePenalty: Map<Int, Float> = emptyMap()
    ): Route? {
        val n = graph.nodeCount
        val gScore = FloatArray(n) { Float.POSITIVE_INFINITY }
        val prev = IntArray(n) { -1 }
        val prevEdge = IntArray(n) { -1 }
        val closed = BooleanArray(n)

        data class Entry(val node: Int, val f: Float)
        val pq = PriorityQueue<Entry>(compareBy { it.f })

        gScore[start] = 0f
        pq.add(Entry(start, heuristic(graph, start, goal)))

        while (pq.isNotEmpty()) {
            val cur = pq.poll().node
            if (closed[cur]) continue
            closed[cur] = true
            if (cur == goal) break

            for (i in graph.neighborsOf(mode, cur)) {
                val next = graph.target(mode, i)
                val penalty = edgePenalty[i] ?: 1f
                val tentative = gScore[cur] + graph.weight(mode, i) * penalty
                if (tentative < gScore[next]) {
                    gScore[next] = tentative
                    prev[next] = cur
                    prevEdge[next] = i
                    pq.add(Entry(next, tentative + heuristic(graph, next, goal)))
                }
            }
        }

        if (gScore[goal] == Float.POSITIVE_INFINITY) return null

        val nodes = ArrayList<Int>()
        val edges = ArrayList<Int>()
        var node = goal
        while (node != -1) {
            nodes.add(node)
            if (prev[node] != -1) edges.add(prevEdge[node])
            node = prev[node]
        }
        nodes.reverse()
        edges.reverse()
        return Route(gScore[goal], nodes.toIntArray(), edges.toIntArray())
    }

    private fun heuristic(g: TrailGraph, a: Int, b: Int): Float {
        val dLat = Math.toRadians((g.lat[b] - g.lat[a]).toDouble())
        val dLon = Math.toRadians((g.lon[b] - g.lon[a]).toDouble())
        val h = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(g.lat[a].toDouble())) *
                cos(Math.toRadians(g.lat[b].toDouble())) *
                sin(dLon / 2).pow(2)
        return (2 * EARTH_R * asin(sqrt(h))).toFloat()
    }
}