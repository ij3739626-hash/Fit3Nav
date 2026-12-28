package com.example.fit3nav.route

import kotlinx.coroutines.CancellationException

class HybridRouteRepository(
    private val primaryProvider: RouteProvider?,  // 카카오맵 / TMAP 구현체 (없으면 바로 폴백)
    private val fallbackProvider: RouteProvider,  // OSRM / BRouter 구현체
    private val quotaManager: QuotaManager
) {
    suspend fun fetchRoute(
        origin: LatLng,
        destination: LatLng,
        mode: TravelMode
    ): Result<RouteResult> {
        if (primaryProvider != null && quotaManager.consumePrimaryQuota()) {
            val primaryResult = primaryProvider.getRoute(origin, destination, mode)
            if (primaryResult.isSuccess) {
                return primaryResult
            }

            val error = primaryResult.exceptionOrNull()
            if (error is CancellationException) {
                throw error
            }
            if (error is QuotaExceededException) {
                quotaManager.tripCircuitBreaker()
            }
            // 일시적 오류여도 이번 요청은 끊기지 않게 오픈소스 폴백으로 처리
        }

        return fallbackProvider.getRoute(origin, destination, mode)
    }
}
