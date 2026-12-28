package com.example.fit3nav.route

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant

private class FakeQuotaStore : QuotaStore {
    private var date: String? = null
    private var count: Int = 0
    private var circuitOpen: Boolean = false

    override fun getDate(): String? = date
    override fun getCount(): Int = count
    override fun isCircuitOpen(): Boolean = circuitOpen

    override fun saveState(date: String, count: Int, circuitOpen: Boolean) {
        this.date = date
        this.count = count
        this.circuitOpen = circuitOpen
    }
}

private class FakeRouteProvider(
    override val providerName: String,
    private val responder: () -> Result<RouteResult>
) : RouteProvider {
    var callCount = 0

    override suspend fun getRoute(
        origin: LatLng,
        destination: LatLng,
        mode: TravelMode
    ): Result<RouteResult> {
        callCount++
        return responder()
    }
}

class HybridRouteRepositoryTest {

    private val origin = LatLng(37.5894, 127.0167)
    private val dest = LatLng(37.5704, 126.9922)
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-28T01:00:00Z"), QuotaManager.SEOUL_ZONE)

    private fun sampleRoute(source: String) = RouteResult(
        source = source,
        totalDistanceMeters = 1000,
        totalDurationSeconds = 600,
        steps = listOf(RouteStep(1000, TurnDirection.ARRIVE, "목적지"))
    )

    @Test
    fun `uses primary when within quota and healthy`() = runTest {
        val quota = QuotaManager(FakeQuotaStore(), dailySoftLimit = 5, clock = fixedClock)
        val primary = FakeRouteProvider("KAKAO_API") { Result.success(sampleRoute("KAKAO_API")) }
        val fallback = FakeRouteProvider("OSRM_FALLBACK") { Result.success(sampleRoute("OSRM_FALLBACK")) }
        val repo = HybridRouteRepository(primary, fallback, quota)

        val result = repo.fetchRoute(origin, dest, TravelMode.DRIVE)

        assertTrue(result.isSuccess)
        assertEquals("KAKAO_API", result.getOrThrow().source)
        assertEquals(1, primary.callCount)
        assertEquals(0, fallback.callCount)
        assertEquals(1, quota.getTodayCount())
    }

    @Test
    fun `falls back and trips circuit breaker on QuotaExceededException`() = runTest {
        val quota = QuotaManager(FakeQuotaStore(), dailySoftLimit = 950, clock = fixedClock)
        val primary = FakeRouteProvider("TMAP_API") { Result.failure(QuotaExceededException("429")) }
        val fallback = FakeRouteProvider("OSRM_FALLBACK") { Result.success(sampleRoute("OSRM_FALLBACK")) }
        val repo = HybridRouteRepository(primary, fallback, quota)

        val first = repo.fetchRoute(origin, dest, TravelMode.WALK)
        val second = repo.fetchRoute(origin, dest, TravelMode.WALK)

        assertEquals("OSRM_FALLBACK", first.getOrThrow().source)
        assertEquals("OSRM_FALLBACK", second.getOrThrow().source)
        assertTrue(quota.isCircuitOpen())
        assertEquals(1, primary.callCount) // 두 번째 요청은 주력 API 호출조차 안 함
        assertEquals(2, fallback.callCount)
    }

    @Test
    fun `falls back on transient error without tripping circuit breaker`() = runTest {
        val quota = QuotaManager(FakeQuotaStore(), dailySoftLimit = 950, clock = fixedClock)
        val primary = FakeRouteProvider("TMAP_API") { Result.failure(RuntimeException("timeout")) }
        val fallback = FakeRouteProvider("OSRM_FALLBACK") { Result.success(sampleRoute("OSRM_FALLBACK")) }
        val repo = HybridRouteRepository(primary, fallback, quota)

        val result = repo.fetchRoute(origin, dest, TravelMode.WALK)

        assertEquals("OSRM_FALLBACK", result.getOrThrow().source)
        assertFalse(quota.isCircuitOpen())
        assertEquals(1, quota.getTodayCount())
    }
}
