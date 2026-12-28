package com.example.fit3nav.route.osrm

import com.google.gson.annotations.SerializedName

data class OsrmRouteResponse(
    val code: String,
    val routes: List<OsrmRoute>? = null
)

data class OsrmRoute(
    val distance: Double, // 총 거리 (m)
    val duration: Double, // 총 소요 시간 (s)
    val legs: List<OsrmLeg> = emptyList()
)

data class OsrmLeg(
    val steps: List<OsrmStep> = emptyList()
)

data class OsrmStep(
    val distance: Double,
    val duration: Double,
    val name: String? = null,
    val ref: String? = null,
    val maneuver: OsrmManeuver
)

data class OsrmManeuver(
    val type: String,               // 예: "turn", "depart", "arrive", "roundabout"
    val modifier: String? = null,   // 예: "left", "right", "slight left", "uturn"
    @SerializedName("location")
    val location: List<Double> = emptyList() // [lon, lat]
)
