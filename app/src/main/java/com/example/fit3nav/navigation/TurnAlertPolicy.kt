package com.example.fit3nav.navigation

import com.example.fit3nav.route.TravelMode

/**
 * 불필요한 연속 진동을 방지하고 회전 지점 접근 시에만 딱 필요한 시점에
 * 핏3 진동 알림이 울리도록 제어하는 정책.
 */
class TurnAlertPolicy(private val mode: TravelMode) {

    // 큰 거리(사전 안내) -> 작은 거리(직전 안내) 순서
    val thresholdsMeters: List<Int> = when (mode) {
        TravelMode.WALK -> listOf(50, 15)
        TravelMode.BIKE -> listOf(100, 30)
        TravelMode.DRIVE -> listOf(300, 80)
    }

    private val firedAlerts = mutableSetOf<Pair<Int, Int>>() // (stepIndex, thresholdMeters)

    /**
     * 현재 스텝에서 남은 거리가 임계 거리 이내에 들어왔고, 아직 해당 임계 거리로
     * 진동 알림을 보내지 않았다면 true를 반환합니다.
     * 한 번에 여러 임계 거리를 건너뛴 경우 가장 가까운 임계 거리를 기준으로 1회만 울리고
     * 상위 임계 거리도 이미 지난 것으로 기록해 중복 진동을 막습니다.
     */
    fun shouldVibrate(stepIndex: Int, distanceToTurnMeters: Int): Boolean {
        val crossedThresholds = thresholdsMeters.filter { distanceToTurnMeters <= it }
        if (crossedThresholds.isEmpty()) return false

        val unnotified = crossedThresholds.filter { (stepIndex to it) !in firedAlerts }
        if (unnotified.isEmpty()) return false

        crossedThresholds.forEach { firedAlerts.add(stepIndex to it) }
        return true
    }

    fun reset() {
        firedAlerts.clear()
    }
}
