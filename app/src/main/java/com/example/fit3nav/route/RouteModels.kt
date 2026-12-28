package com.example.fit3nav.route

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class TravelMode(val labelKo: String, val averageSpeedMps: Double) {
    WALK("도보", 1.3),
    BIKE("자전거", 4.5),
    DRIVE("자동차", 9.0)
}

enum class TurnDirection(val symbol: String, val label: String) {
    STRAIGHT("↑", "직진"),
    LEFT("↰", "좌회전"),
    RIGHT("↱", "우회전"),
    SLIGHT_LEFT("↖", "왼쪽 방향"),
    SLIGHT_RIGHT("↗", "오른쪽 방향"),
    UTURN("↺", "유턴"),
    ARRIVE("●", "목적지 도착")
}

data class LatLng(
    val latitude: Double,
    val longitude: Double
) {
    /**
     * Pure Kotlin Haversine distance in meters so GPS tracking and tests
     * do not depend on android.location.Location.
     */
    fun distanceToMeters(other: LatLng): Double {
        val earthRadius = 6_371_000.0
        val dLat = Math.toRadians(other.latitude - latitude)
        val dLon = Math.toRadians(other.longitude - longitude)
        val lat1 = Math.toRadians(latitude)
        val lat2 = Math.toRadians(other.latitude)

        val a = sin(dLat / 2).pow(2) +
            cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadius * c
    }
}

data class RouteStep(
    val distanceMeters: Int,
    val direction: TurnDirection,
    val roadName: String?,                // 없으면 null (포맷터에서 대체 문구 처리)
    val maneuverLocation: LatLng? = null, // 다음 회전(또는 도착) 지점 좌표
    val instruction: String? = null       // 원본 엔진의 상세 안내 문구(선택)
)

data class RouteResult(
    val source: String,                   // 예: "KAKAO_API", "TMAP_API", "OSRM_FALLBACK"
    val totalDistanceMeters: Int,
    val totalDurationSeconds: Int,
    val steps: List<RouteStep>
)

class QuotaExceededException(message: String, cause: Throwable? = null) : Exception(message, cause)

interface RouteProvider {
    val providerName: String
    suspend fun getRoute(
        origin: LatLng,
        destination: LatLng,
        mode: TravelMode
    ): Result<RouteResult>
}
