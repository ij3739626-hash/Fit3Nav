package com.example.fit3nav.route.osrm

import com.example.fit3nav.route.LatLng
import com.example.fit3nav.route.QuotaExceededException
import com.example.fit3nav.route.RouteProvider
import com.example.fit3nav.route.RouteResult
import com.example.fit3nav.route.RouteStep
import com.example.fit3nav.route.TravelMode
import com.example.fit3nav.route.TurnDirection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class OsrmRouteProvider(
    baseUrl: String = "https://router.project-osrm.org/", // 실서비스·장기 운영 시 자체 구축 서버 주소로 교체 권장
    private val userAgent: String = "Fit3NavApp/1.0 (Android)"
) : RouteProvider {

    override val providerName: String = "OSRM_FALLBACK"

    private val api: OsrmApiService by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", userAgent)
                    .build()
                chain.proceed(request)
            }
            .build()

        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OsrmApiService::class.java)
    }

    override suspend fun getRoute(
        origin: LatLng,
        destination: LatLng,
        mode: TravelMode
    ): Result<RouteResult> = withContext(Dispatchers.IO) {
        try {
            // OSRM은 "경도,위도;경도,위도" 순서 사용
            val coords = "${origin.longitude},${origin.latitude};${destination.longitude},${destination.latitude}"
            val profile = when (mode) {
                TravelMode.DRIVE -> "driving"
                TravelMode.BIKE -> "cycling"
                TravelMode.WALK -> "walking"
            }

            val response = api.getRoute(profile = profile, coordinates = coords)
            if (response.code != "Ok" || response.routes.isNullOrEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("OSRM 경로 응답 실패: ${response.code}")
                )
            }

            val bestRoute = response.routes.first()
            val rawSteps = bestRoute.legs.flatMap { it.steps }
            val mappedSteps = mapSteps(rawSteps)

            Result.success(
                RouteResult(
                    source = providerName,
                    totalDistanceMeters = bestRoute.distance.toInt(),
                    totalDurationSeconds = bestRoute.duration.toInt(),
                    steps = mappedSteps
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (he: HttpException) {
            if (he.code() == 429) {
                Result.failure(QuotaExceededException("OSRM HTTP 429 Rate Limit", he))
            } else {
                Result.failure(he)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun mapSteps(rawSteps: List<OsrmStep>): List<RouteStep> {
        if (rawSteps.isEmpty()) return emptyList()

        // OSRM에서 step[i].distance는 step[i] 구간을 따라 이동하는 거리이고,
        // 그 구간 끝에서 수행할 다음 회전 방향과 좌표는 step[i + 1].maneuver에 들어 있습니다.
        return buildList {
            for (i in rawSteps.indices) {
                val current = rawSteps[i]
                val next = rawSteps.getOrNull(i + 1)

                if (next != null) {
                    val roadLabel = next.name?.takeIf { it.isNotBlank() }
                        ?: next.ref?.takeIf { it.isNotBlank() }
                        ?: current.name?.takeIf { it.isNotBlank() }
                        ?: current.ref?.takeIf { it.isNotBlank() }

                    add(
                        RouteStep(
                            distanceMeters = current.distance.toInt(),
                            direction = mapDirection(next.maneuver.type, next.maneuver.modifier),
                            roadName = roadLabel,
                            maneuverLocation = next.maneuver.toLatLng()
                        )
                    )
                } else if (current.maneuver.type == "arrive") {
                    add(
                        RouteStep(
                            distanceMeters = 0,
                            direction = TurnDirection.ARRIVE,
                            roadName = current.name?.takeIf { it.isNotBlank() },
                            maneuverLocation = current.maneuver.toLatLng()
                        )
                    )
                }
            }
        }
    }

    private fun OsrmManeuver.toLatLng(): LatLng? {
        if (location.size < 2) return null
        return LatLng(latitude = location[1], longitude = location[0])
    }

    private fun mapDirection(type: String, modifier: String?): TurnDirection {
        if (type == "arrive") return TurnDirection.ARRIVE
        return when (modifier) {
            "left", "sharp left" -> TurnDirection.LEFT
            "slight left" -> TurnDirection.SLIGHT_LEFT
            "right", "sharp right" -> TurnDirection.RIGHT
            "slight right" -> TurnDirection.SLIGHT_RIGHT
            "uturn" -> TurnDirection.UTURN
            "straight" -> TurnDirection.STRAIGHT
            else -> TurnDirection.STRAIGHT
        }
    }
}
