package com.example.fit3nav.route

import android.content.Context
import com.example.fit3nav.BuildConfig
import com.example.fit3nav.route.kakao.KakaoRouteProvider
import com.example.fit3nav.route.osrm.OsrmRouteProvider
import com.example.fit3nav.route.tmap.TmapRouteProvider

object RouteProviderFactory {

    private const val KAKAO_PREFS = "quota_kakao_prefs"
    private const val TMAP_PREFS = "quota_tmap_prefs"

    fun createOsrmFallback(): OsrmRouteProvider {
        return OsrmRouteProvider(baseUrl = BuildConfig.OSRM_BASE_URL)
    }

    fun createQuotaManager(context: Context, mode: TravelMode): QuotaManager {
        val prefsName = when (mode) {
            TravelMode.DRIVE -> if (BuildConfig.KAKAO_REST_API_KEY.isNotBlank()) KAKAO_PREFS else TMAP_PREFS
            TravelMode.WALK -> TMAP_PREFS
            TravelMode.BIKE -> SharedPreferencesQuotaStore.DEFAULT_PREFS_NAME
        }
        return QuotaManager(
            context = context,
            dailySoftLimit = QuotaManager.DEFAULT_DAILY_SOFT_LIMIT,
            prefsName = prefsName
        )
    }

    fun createRepository(context: Context, mode: TravelMode): HybridRouteRepository {
        val fallback = createOsrmFallback()
        val quotaManager = createQuotaManager(context, mode)

        val primary: RouteProvider? = when (mode) {
            TravelMode.DRIVE -> when {
                BuildConfig.KAKAO_REST_API_KEY.isNotBlank() ->
                    KakaoRouteProvider(BuildConfig.KAKAO_REST_API_KEY)
                BuildConfig.TMAP_APP_KEY.isNotBlank() ->
                    TmapRouteProvider(BuildConfig.TMAP_APP_KEY)
                else -> null
            }
            TravelMode.WALK -> if (BuildConfig.TMAP_APP_KEY.isNotBlank()) {
                TmapRouteProvider(BuildConfig.TMAP_APP_KEY)
            } else {
                null
            }
            TravelMode.BIKE -> null // 기본 무료 API는 OSRM 자전거 폴백 사용
        }

        return HybridRouteRepository(
            primaryProvider = primary,
            fallbackProvider = fallback,
            quotaManager = quotaManager
        )
    }
}
