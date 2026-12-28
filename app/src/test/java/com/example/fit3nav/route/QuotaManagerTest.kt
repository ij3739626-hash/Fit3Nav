package com.example.fit3nav.route

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

private class InMemoryQuotaStore : QuotaStore {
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

private class MutableClock(
    private var instant: Instant,
    private val zone: ZoneId = QuotaManager.SEOUL_ZONE
) : Clock() {
    override fun getZone(): ZoneId = zone
    override fun withZone(zone: ZoneId): Clock = MutableClock(instant, zone)
    override fun instant(): Instant = instant
    fun setInstant(newInstant: Instant) {
        instant = newInstant
    }
}

class QuotaManagerTest {

    @Test
    fun `enforces daily soft limit`() = runTest {
        val store = InMemoryQuotaStore()
        val clock = MutableClock(Instant.parse("2026-12-28T01:00:00Z")) // KST 10:00
        val manager = QuotaManager(store, dailySoftLimit = 3, clock = clock)

        assertTrue(manager.consumePrimaryQuota())
        assertTrue(manager.consumePrimaryQuota())
        assertTrue(manager.consumePrimaryQuota())
        assertFalse(manager.consumePrimaryQuota())
        assertFalse(manager.canUsePrimaryApi())
        assertEquals(3, manager.getTodayCount())
    }

    @Test
    fun `circuit breaker blocks until KST midnight then resets`() = runTest {
        val store = InMemoryQuotaStore()
        // 2026-12-28 23:55 KST = 2026-12-28 14:55 UTC
        val clock = MutableClock(Instant.parse("2026-12-28T14:55:00Z"))
        val manager = QuotaManager(store, dailySoftLimit = 950, clock = clock)

        assertTrue(manager.consumePrimaryQuota())
        manager.tripCircuitBreaker()

        assertFalse(manager.canUsePrimaryApi())
        assertFalse(manager.consumePrimaryQuota())
        assertTrue(manager.isCircuitOpen())

        // 10분 후 -> 2026-12-29 00:05 KST = 2026-12-28 15:05 UTC (자정 통과)
        clock.setInstant(Instant.parse("2026-12-28T15:05:00Z"))

        assertTrue(manager.canUsePrimaryApi())
        assertFalse(manager.isCircuitOpen())
        assertEquals(0, manager.getTodayCount())
        assertTrue(manager.consumePrimaryQuota())
        assertEquals(1, manager.getTodayCount())
    }

    @Test
    fun `concurrent consume calls do not exceed limit`() = runTest {
        val store = InMemoryQuotaStore()
        val clock = MutableClock(Instant.parse("2026-12-28T01:00:00Z"))
        val manager = QuotaManager(store, dailySoftLimit = 10, clock = clock)

        val results = (1..30).map {
            async { manager.consumePrimaryQuota() }
        }.awaitAll()

        assertEquals(10, results.count { it })
        assertEquals(10, manager.getTodayCount())
    }
}
