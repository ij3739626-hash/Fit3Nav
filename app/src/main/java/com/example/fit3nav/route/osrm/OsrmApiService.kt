package com.example.fit3nav.route.osrm

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface OsrmApiService {
    @GET("route/v1/{profile}/{coordinates}")
    suspend fun getRoute(
        @Path("profile") profile: String,
        @Path(value = "coordinates", encoded = true) coordinates: String,
        @Query("steps") steps: Boolean = true,
        @Query("overview") overview: String = "false", // 알림 전용이면 false로 데이터 절약
        @Query("alternatives") alternatives: Boolean = false
    ): OsrmRouteResponse
}
