package com.example.fit3nav.navigation

import com.example.fit3nav.route.LatLng
import com.example.fit3nav.route.RouteResult
import com.example.fit3nav.route.RouteStep
import com.example.fit3nav.route.TravelMode
import com.example.fit3nav.route.TurnDirection
import kotlin.math.roundToLong

data class NavigationUpdate(
    val stepIndex: Int,
    val nextStep: RouteStep,
    val remainingDistanceMeters: Int,
    val remainingSeconds: Long,
    val shouldVibrate: Boolean,
    val arrived: Boolean
)

/**
 * GPS 위치 갱신마다 다음 회전 지점까지의 남은 거리 계산,
 * 회전 지점 통과 시 자동 스텝 전환, 진동 여부 판단을 수행합니다.
 */
class NavigationTracker(
    private val route: RouteResult,
    private val mode: TravelMode,
    private val alertPolicy: TurnAlertPolicy = TurnAlertPolicy(mode)
) {
    private var currentStepIndex: Int = 0

    private val passThresholdMeters: Double = when (mode) {
        TravelMode.WALK -> 15.0
        TravelMode.BIKE -> 25.0
        TravelMode.DRIVE -> 40.0
    }

    fun onLocationUpdate(currentLocation: LatLng): NavigationUpdate {
        val steps = route.steps
        if (steps.isEmpty()) {
            val arriveStep = RouteStep(0, TurnDirection.ARRIVE, null)
            return NavigationUpdate(
                stepIndex = 0,
                nextStep = arriveStep,
                remainingDistanceMeters = 0,
                remainingSeconds = 0L,
                shouldVibrate = alertPolicy.shouldVibrate(0, 0),
                arrived = true
            )
        }

        // 현재 스텝의 회전 지점을 통과했으면 다음 스텝으로 진행
        while (currentStepIndex < steps.lastIndex) {
            val target = steps[currentStepIndex].maneuverLocation ?: break
            if (currentLocation.distanceToMeters(target) <= passThresholdMeters) {
                currentStepIndex++
            } else {
                break
            }
        }

        val activeStep = steps[currentStepIndex]
        val distanceToNextTurn = activeStep.maneuverLocation
            ?.distanceToMeters(currentLocation)
            ?.toInt()
            ?: activeStep.distanceMeters

        val remainingAfterActive = steps
            .drop(currentStepIndex + 1)
            .sumOf { it.distanceMeters }
        val totalRemainingDistance = (distanceToNextTurn + remainingAfterActive).coerceAtLeast(0)

        val remainingSeconds = estimateRemainingSeconds(totalRemainingDistance)
        val isArrived = activeStep.direction == TurnDirection.ARRIVE &&
            distanceToNextTurn <= passThresholdMeters.toInt()

        val vibrate = if (isArrived) {
            alertPolicy.shouldVibrate(currentStepIndex, 0)
        } else {
            alertPolicy.shouldVibrate(currentStepIndex, distanceToNextTurn)
        }

        return NavigationUpdate(
            stepIndex = currentStepIndex,
            nextStep = activeStep.copy(distanceMeters = distanceToNextTurn),
            remainingDistanceMeters = totalRemainingDistance,
            remainingSeconds = remainingSeconds,
            shouldVibrate = vibrate,
            arrived = isArrived
        )
    }

    private fun estimateRemainingSeconds(remainingMeters: Int): Long {
        if (route.totalDistanceMeters > 0 && route.totalDurationSeconds > 0) {
            val ratio = remainingMeters.toDouble() / route.totalDistanceMeters.toDouble()
            return (route.totalDurationSeconds * ratio).roundToLong().coerceAtLeast(0L)
        }
        return (remainingMeters / mode.averageSpeedMps).roundToLong().coerceAtLeast(0L)
    }
}
