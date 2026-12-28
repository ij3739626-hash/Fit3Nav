package com.example.fit3nav.search

import com.example.fit3nav.route.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class PlaceSearchResult(
    val name: String,
    val address: String,
    val location: LatLng
)

data class NominatimPlaceDto(
    val lat: String,
    val lon: String,
    val name: String? = null,
    @com.google.gson.annotations.SerializedName("display_name")
    val displayName: String? = null
)

interface NominatimApiService {
    @GET("search")
    suspend fun searchPlaces(
        @Query("q") query: String,
        @Query("format") format: String = "json",
        @Query("limit") limit: Int = 5,
        @Query("countrycodes") countryCodes: String = "kr",
        @Query("accept-language") language: String = "ko"
    ): List<NominatimPlaceDto>
}

/**
 * 무료(0원 · API 키 불필요) OpenStreetMap Nominatim 기반 장소/주소 검색기.
 * 위도·경도를 직접 입력하지 않고 "강남역", "경복궁", "서울시청" 등으로 검색합니다.
 */
class PlaceSearchClient(
    baseUrl: String = "https://nominatim.openstreetmap.org/",
    private val userAgent: String = "Fit3NavApp/1.1 (Android; GalaxyFit3Companion)"
) {
    private val api: NominatimApiService by lazy {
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
            .create(NominatimApiService::class.java)
    }

    suspend fun search(query: String): Result<List<PlaceSearchResult>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.success(emptyList())
        }
        try {
            val response = api.searchPlaces(query = trimmed)
            Result.success(mapResults(response))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun mapResults(items: List<NominatimPlaceDto>): List<PlaceSearchResult> {
        return items.mapNotNull { dto ->
            val lat = dto.lat.toDoubleOrNull() ?: return@mapNotNull null
            val lon = dto.lon.toDoubleOrNull() ?: return@mapNotNull null
            val fullAddress = dto.displayName?.trim().orEmpty()
            val title = dto.name?.takeIf { it.isNotBlank() }
                ?: fullAddress.substringBefore(",").takeIf { it.isNotBlank() }
                ?: "검색 결과"

            PlaceSearchResult(
                name = title,
                address = fullAddress.ifBlank { title },
                location = LatLng(latitude = lat, longitude = lon)
            )
        }
    }
}
