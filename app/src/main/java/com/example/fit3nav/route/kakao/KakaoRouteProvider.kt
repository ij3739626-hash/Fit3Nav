package com.example.fit3nav.route.kakao

import com.example.fit3nav.route.LatLng
import com.example.fit3nav.route.QuotaExceededException
import com.example.fit3nav.route.RouteProvider
import com.example.fit3nav.route.RouteResult
import com.example.fit3nav.route.RouteStep
import com.example.fit3nav.route.TravelMode
import com.example.fit3nav.route.TurnDirection
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface KakaoNaviApiService {
    @GET("v1/directions")
    suspend fun getDirections(
        @Header("Authorization") authorization: String,
        @Query("origin") origin: String,
        @Query("destination") destination: String,
        @Query("priority") priority: String = "RECOMMEND"
    ): KakaoDirectionsResponse
}

data class KakaoDirectionsResponse(
    val routes: List<KakaoRoute> = emptyList()
)

data class KakaoRoute(
    @SerializedName("result_code") val resultCode: Int = 0,
    val summary: KakaoSummary? = null,
    val sections: List<KakaoSection> = emptyList()
)

data class KakaoSummary(
    val distance: Int = 0,
    val duration: Int = 0
)

data class KakaoSection(
    val guides: List<KakaoGuide> = emptyList()
)

data class KakaoGuide(
    val name: String? = null,
    val x: Double? = null, // lon
    val y: Double? = null, // lat
    val distance: Int = 0,
    val guidance: String? = null,
    val type: Int = 0
)

/**
 * 카카오 모빌리티 길찾기 API 구현체 (자동차 전용).
 * 도보/자전거 요청은 실패를 반환해 HybridRouteRepository가 TMAP 또는 OSRM으로 자동 전환하도록 합니다.
 */
class KakaoRouteProvider(
    private val restApiKey: String,
    baseUrl: String = "https://apis-navi.kakaomobility.com/"
) : RouteProvider {

    override val providerName: String = "KAKAO_API"

    private val api: KakaoNaviApiService by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(KakaoNaviApiService::class.java)
    }

    override suspend fun getRoute(
        origin: LatLng,
        destination: LatLng,
        mode: TravelMode
    ): Result<RouteResult> = withContext(Dispatchers.IO) {
        if (restApiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("KAKAO_REST_API_KEY가 설정되지 않았습니다."))
        }
        if (mode != TravelMode.DRIVE) {
            return@withContext Result.failure(
                UnsupportedOperationException("카카오 모빌리티 길찾기 API는 현재 자동차(DRIVE)만 지원합니다.")
            )
        }

        try {
            val response = api.getDirections(
                authorization = "KakaoAK $restApiKey",
                origin = "${origin.longitude},${origin.latitude}",
                destination = "${destination.longitude},${destination.latitude}"
            )
            val route = response.routes.firstOrNull()
            if (route == null || route.resultCode != 0 || route.summary == null) {
                return@withContext Result.failure(
                    IllegalStateException("카카오 경로 응답 실패: code=${route?.resultCode}")
                )
            }

            val steps = route.sections
                .flatMap { it.guides }
                .map { guide ->
                    val location = if (guide.x != null && guide.y != null) {
                        LatLng(latitude = guide.y, longitude = guide.x)
                    } else {
                        null
                    }
                    RouteStep(
                        distanceMeters = guide.distance,
                        direction = mapKakaoTurnType(guide.type),
                        roadName = guide.name?.takeIf { it.isNotBlank() },
                        maneuverLocation = location,
                        instruction = guide.guidance
                    )
                }

            Result.success(
                RouteResult(
                    source = providerName,
                    totalDistanceMeters = route.summary.distance,
                    totalDurationSeconds = route.summary.duration,
                    steps = steps
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (he: HttpException) {
            if (he.code() == 429) {
                Result.failure(QuotaExceededException("카카오 API 일일 쿼터 초과 (HTTP 429)", he))
            } else {
                Result.failure(he)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun mapKakaoTurnType(type: Int): TurnDirection = when (type) {
        1, 2, 100 -> TurnDirection.STRAIGHT
        3, 4 -> TurnDirection.LEFT
        5, 6 -> TurnDirection.RIGHT
        7 -> TurnDirection.SLIGHT_LEFT
        8 -> TurnDirection.SLIGHT_RIGHT
        14 -> TurnDirection.UTURN
        101 -> TurnDirection.ARRIVE
        else -> TurnDirection.STRAIGHT
    }
}
