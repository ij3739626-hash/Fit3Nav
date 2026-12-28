package com.example.fit3nav.navigation

import com.example.fit3nav.route.LatLng
import com.example.fit3nav.route.RouteResult
import com.example.fit3nav.route.RouteStep
import com.example.fit3nav.route.TravelMode
import com.example.fit3nav.route.TurnDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnAlertPolicyAndTrackerTest {

    @Test
    fun `vibrates only once per threshold on approach`() {
        val policy = TurnAlertPolicy(TravelMode.WALK) // thresholds: 50m, 15m

        assertFalse(policy.shouldVibrate(stepIndex = 0, distanceToTurnMeters = 80))
        assertTrue(policy.shouldVibrate(stepIndex = 0, distanceToTurnMeters = 48))
        assertFalse(policy.shouldVibrate(stepIndex = 0, distanceToTurnMeters = 45)) // 중복 진동 방지
        assertFalse(policy.shouldVibrate(stepIndex = 0, distanceToTurnMeters = 30))
        assertTrue(policy.shouldVibrate(stepIndex = 0, distanceToTurnMeters = 12))
        assertFalse(policy.shouldVibrate(stepIndex = 0, distanceToTurnMeters = 10)) // 중복 진동 방지
    }

    @Test
    fun `advances step when passing maneuver location`() {
        val turnLocation = LatLng(37.5700, 126.9900)
        val arriveLocation = LatLng(37.5710, 126.9910)
        val route = RouteResult(
            source = "OSRM_FALLBACK",
            totalDistanceMeters = 250,
            totalDurationSeconds = 200,
            steps = listOf(
                RouteStep(100, TurnDirection.LEFT, "종로", maneuverLocation = turnLocation),
                RouteStep(150, TurnDirection.ARRIVE, "목적지", maneuverLocation = arriveLocation)
            )
        )
        val tracker = NavigationTracker(route, TravelMode.WALK)

        // 첫 번째 회전 지점 통과 직후 -> 다음 스텝(ARRIVE)으로 자동 전환
        val update = tracker.onLocationUpdate(LatLng(37.57005, 126.99005))
        assertEquals(1, update.stepIndex)
        assertEquals(TurnDirection.ARRIVE, update.nextStep.direction)
        assertFalse(update.arrived)

        // 도착 지점 도달
        val finalUpdate = tracker.onLocationUpdate(arriveLocation)
        assertTrue(finalUpdate.arrived)
        assertTrue(finalUpdate.shouldVibrate)
    }
}
