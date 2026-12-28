package com.example.fit3nav.notification

import com.example.fit3nav.route.RouteStep
import com.example.fit3nav.route.TurnDirection
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class Fit3NotificationFormatterTest {

    // 2026-12-28 05:00 UTC = 2026-12-28 14:00 KST
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-28T05:00:00Z"), ZoneId.of("Asia/Seoul"))

    @Test
    fun `uses fallback intersection label when road name is null or blank`() {
        val step = RouteStep(
            distanceMeters = 120,
            direction = TurnDirection.LEFT,
            roadName = "   "
        )
        val formatted = Fit3NotificationFormatter.format(
            nextStep = step,
            remainingDistanceMeters = 1450,
            remainingSeconds = 600L,
            clock = fixedClock
        )

        assertEquals("↰ 120m 후 좌회전", formatted.title)
        assertEquals("다음 교차로 방면 · 남은 1.5km · 14:10 도착", formatted.body)
    }

    @Test
    fun `formats arrival message cleanly`() {
        val step = RouteStep(
            distanceMeters = 5,
            direction = TurnDirection.ARRIVE,
            roadName = "경복궁"
        )
        val formatted = Fit3NotificationFormatter.format(
            nextStep = step,
            remainingDistanceMeters = 5,
            remainingSeconds = 0L,
            clock = fixedClock
        )

        assertEquals("● 목적지 도착", formatted.title)
        assertEquals("길안내를 종료합니다 · 14:00 도착", formatted.body)
    }
}
