package com.example.fit3nav.route

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

interface QuotaStore {
    fun getDate(): String?
    fun getCount(): Int
    fun isCircuitOpen(): Boolean
    fun saveState(date: String, count: Int, circuitOpen: Boolean)
}

class SharedPreferencesQuotaStore(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME
) : QuotaStore {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun getDate(): String? = prefs.getString(KEY_DATE, null)

    override fun getCount(): Int = prefs.getInt(KEY_COUNT, 0)

    override fun isCircuitOpen(): Boolean = prefs.getBoolean(KEY_CIRCUIT_OPEN, false)

    override fun saveState(date: String, count: Int, circuitOpen: Boolean) {
        prefs.edit()
            .putString(KEY_DATE, date)
            .putInt(KEY_COUNT, count)
            .putBoolean(KEY_CIRCUIT_OPEN, circuitOpen)
            .apply()
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "api_quota_prefs"
        private const val KEY_DATE = "quota_date"
        private const val KEY_COUNT = "quota_count"
        private const val KEY_CIRCUIT_OPEN = "circuit_open"
    }
}

class QuotaManager(
    private val store: QuotaStore,
    val dailySoftLimit: Int = DEFAULT_DAILY_SOFT_LIMIT,
    private val clock: Clock = Clock.system(SEOUL_ZONE)
) {
    constructor(
        context: Context,
        dailySoftLimit: Int = DEFAULT_DAILY_SOFT_LIMIT,
        prefsName: String = SharedPreferencesQuotaStore.DEFAULT_PREFS_NAME
    ) : this(
        store = SharedPreferencesQuotaStore(context, prefsName),
        dailySoftLimit = dailySoftLimit,
        clock = Clock.system(SEOUL_ZONE)
    )

    private val mutex = Mutex()

    private fun todayKey(): String = LocalDate.now(clock.withZone(SEOUL_ZONE)).toString()

    private fun resetIfNewDay() {
        val today = todayKey()
        if (store.getDate() != today) {
            store.saveState(date = today, count = 0, circuitOpen = false)
        }
    }

    /** 주력 국내 API를 호출해도 되는지 확인 */
    suspend fun canUsePrimaryApi(): Boolean = mutex.withLock {
        resetIfNewDay()
        !store.isCircuitOpen() && store.getCount() < dailySoftLimit
    }

    /** 주력 API 호출 시도 시 카운트 증가 (네트워크 요청 직전 호출 권장) */
    suspend fun consumePrimaryQuota(): Boolean = mutex.withLock {
        resetIfNewDay()
        if (store.isCircuitOpen() || store.getCount() >= dailySoftLimit) {
            return@withLock false
        }
        store.saveState(
            date = todayKey(),
            count = store.getCount() + 1,
            circuitOpen = false
        )
        true
    }

    /** HTTP 429·쿼터 초과 응답을 받으면 오늘 자정(KST)까지 주력 API 차단 */
    suspend fun tripCircuitBreaker() = mutex.withLock {
        resetIfNewDay()
        store.saveState(
            date = todayKey(),
            count = store.getCount(),
            circuitOpen = true
        )
    }

    suspend fun getTodayCount(): Int = mutex.withLock {
        resetIfNewDay()
        store.getCount()
    }

    suspend fun isCircuitOpen(): Boolean = mutex.withLock {
        resetIfNewDay()
        store.isCircuitOpen()
    }

    companion object {
        const val DEFAULT_DAILY_SOFT_LIMIT = 950
        val SEOUL_ZONE: ZoneId = ZoneId.of("Asia/Seoul")
    }
}
