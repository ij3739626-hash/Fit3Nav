package com.example.fit3nav.route.tmap

import com.example.fit3nav.route.LatLng
import com.example.fit3nav.route.QuotaExceededException
import com.example.fit3nav.route.RouteProvider
import com.example.fit3nav.route.RouteResult
import com.example.fit3nav.route.RouteStep
import com.example.fit3nav.route.TravelMode
import com.example.fit3nav.route.TurnDirection
import com.google.gson.JsonElement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

interface TmapApiService {
    @POST("tmap/routes/pedestrian?version=1&format=json")
    suspend fun getPedestrianRoute(
        @Header("appKey") appKey: String,
        @Body body: TmapRouteRequest
    ): TmapGeoJsonResponse

    @POST("tmap/routes?version=1&format=json")
    suspend fun getCarRoute(
        @Header("appKey") appKey: String,
        @Body body: TmapRouteRequest
    ): TmapGeoJsonResponse
}

data class TmapRouteRequest(
    val startX: String,
    val startY: String,
    val endX: String,
    val endY: String,
    val startName: String = "출발지",
    val endName: String = "도착지",
    val reqCoordType: String = "WGS84GEO",
    val resCoordType: String = "WGS84GEO"
)

data class TmapGeoJsonResponse(
    val features: List<TmapFeature> = emptyList()
)

data class TmapFeature(
    val geometry: TmapGeometry? = null,
    val properties: TmapProperties? = null
)

data class TmapGeometry(
    val type: String? = null,
    val coordinates: JsonElement? = null
)

data class TmapProperties(
    val totalDistance: Int? = null,
    val totalTime: Int? = null,
    val distance: Int? = null,
    val name: String? = null,
    val description: String? = null,
    val turnType: Int? = null
)

/**
 * TMAP 경로 안내 REST API 구현체 (도보/자동차 지원).
 * 자전거 요청은 OSRM 폴백으로 전환됩니다.
 */
class TmapRouteProvider(
    private val appKey: String,
    baseUrl: String = "https://apis.openapi.sk.com/"
) : RouteProvider {

    override val providerName: String = "TMAP_API"

    private val api: TmapApiService by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(TmapApiService::class.java)
    }

    override suspend fun getRoute(
        origin: LatLng,
        destination: LatLng,
        mode: TravelMode
    ): Result<RouteResult> = withContext(Dispatchers.IO) {
        if (appKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("TMAP_APP_KEY가 설정되지 않았습니다."))
        }
        if (mode == TravelMode.BIKE) {
            return@withContext Result.failure(
                UnsupportedOperationException("TMAP 기본 무료 API는 자전거 경로를 지원하지 않습니다.")
            )
        }

        try {
            val request = TmapRouteRequest(
                startX = origin.longitude.toString(),
                startY = origin.latitude.toString(),
                endX = destination.longitude.toString(),
                endY = destination.latitude.toString()
            )
            val response = when (mode) {
                TravelMode.WALK -> api.getPedestrianRoute(appKey, request)
                TravelMode.DRIVE -> api.getCarRoute(appKey, request)
                TravelMode.BIKE -> error("unreachable")
            }

            val firstProps = response.features.firstOrNull()?.properties
            val totalDist = firstProps?.totalDistance ?: 0
            val totalTime = firstProps?.totalTime ?: 0

            val steps = response.features
                .filter { it.geometry?.type == "Point" && it.properties != null }
                .map { feature ->
                    val props = feature.properties!!
                    val pointCoords = feature.geometry?.coordinates?.takeIf { it.isJsonArray }?.asJsonArray
                    val location = if (pointCoords != null && pointCoords.size() >= 2) {
                        LatLng(
                            latitude = pointCoords[1].asDouble,
                            longitude = pointCoords[0].asDouble
                        )
                    } else {
                        null
                    }
                    RouteStep(
                        distanceMeters = props.distance ?: 0,
                        direction = mapTmapTurnType(props.turnType ?: 11),
                        roadName = props.name?.takeIf { it.isNotBlank() },
                        maneuverLocation = location,
                        instruction = props.description
                    )
                }

            Result.success(
                RouteResult(
                    source = providerName,
                    totalDistanceMeters = totalDist,
                    totalDurationSeconds = totalTime,
                    steps = steps
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (he: HttpException) {
            if (he.code() == 429) {
                Result.failure(QuotaExceededException("TMAP API 일일 쿼터 초과 (HTTP 429)", he))
            } else {
                Result.failure(he)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun mapTmapTurnType(turnType: Int): TurnDirection = when (turnType) {
        11 -> TurnDirection.STRAIGHT
        12, 16, 17 -> TurnDirection.LEFT
        13, 18, 19 -> TurnDirection.RIGHT
        14 -> TurnDirection.UTURN
        201 -> TurnDirection.ARRIVE
        else -> TurnDirection.STRAIGHT
    }
}
