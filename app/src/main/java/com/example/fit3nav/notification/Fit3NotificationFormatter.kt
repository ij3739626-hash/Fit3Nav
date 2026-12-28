package com.example.fit3nav.notification

import com.example.fit3nav.route.RouteStep
import com.example.fit3nav.route.TurnDirection
import java.time.Clock
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Fit3NotificationText(
    val title: String, // 1줄: 방향 기호 + 남은 거리 + 회전 방향
    val body: String   // 2줄: 도로/방면 + 총 남은 거리/도착 예정
)

object Fit3NotificationFormatter {
    private val etaFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val seoulZone = ZoneId.of("Asia/Seoul")

    fun format(
        nextStep: RouteStep,
        remainingDistanceMeters: Int,
        remainingSeconds: Long,
        clock: Clock = Clock.system(seoulZone)
    ): Fit3NotificationText {
        val safeStepDistance = nextStep.distanceMeters.coerceAtLeast(0)
        val safeRemainingDistance = remainingDistanceMeters.coerceAtLeast(0)
        val safeRemainingSeconds = remainingSeconds.coerceAtLeast(0L)

        val title = if (nextStep.direction == TurnDirection.ARRIVE && safeStepDistance <= 20) {
            "${nextStep.direction.symbol} ${nextStep.direction.label}"
        } else {
            val distText = formatDistance(safeStepDistance)
            "${nextStep.direction.symbol} ${distText} 후 ${nextStep.direction.label}"
        }

        val roadText = nextStep.roadName?.takeIf { it.isNotBlank() } ?: "다음 교차로"
        val totalDistText = formatDistance(safeRemainingDistance)
        val etaText = LocalTime.now(clock.withZone(seoulZone))
            .plusSeconds(safeRemainingSeconds)
            .format(etaFormatter)

        val body = if (nextStep.direction == TurnDirection.ARRIVE && safeRemainingDistance <= 20) {
            "길안내를 종료합니다 · $etaText 도착"
        } else {
            "$roadText 방면 · 남은 $totalDistText · $etaText 도착"
        }

        return Fit3NotificationText(title = title, body = body)
    }

    fun formatDistance(meters: Int): String {
        val clamped = meters.coerceAtLeast(0)
        return if (clamped < 1000) {
            "${clamped}m"
        } else {
            String.format(Locale.US, "%.1fkm", clamped / 1000.0)
        }
    }
}
