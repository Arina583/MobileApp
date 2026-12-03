package com.example.forestRoute.data

data class RouteResult(
    val distanceMeters: Float,                          // длина маршрута в метрах
    val points: List<Pair<Double, Double>>,
    val startTailMeters: Float = 0f,
    val endTailMeters: Float = 0f,
    val routeEdges: IntArray = IntArray(0)   // индексы рёбер графа для штрафования
)
