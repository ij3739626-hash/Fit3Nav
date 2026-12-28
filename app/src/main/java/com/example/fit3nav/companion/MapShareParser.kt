package com.example.fit3nav.companion

import com.example.fit3nav.route.LatLng

/**
 * 네이버지도 · 카카오맵 · 구글지도 등에서 "공유 → Fit3Nav" 또는 `geo:` 인텐트로
 * 전달된 텍스트/URL에서 위도·경도 목적지를 추출합니다.
 */
object MapShareParser {

    private val geoRegex = Regex("""geo:(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
    private val latLonParamRegex = Regex("""(?:dlat|lat|el|y)=(-?\d+(?:\.\d+)?)[^0-9\-]+(?:dlng|dlon|lng|lon|elng|x)=(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val atCoordsRegex = Regex("""@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
    private val queryCoordsRegex = Regex("""[?&](?:q|ll|destination)=(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val plainPairRegex = Regex("""(-?\d{1,3}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)""")

    fun parseDestination(rawInput: String?): LatLng? {
        if (rawInput.isNullOrBlank()) return null
        val text = rawInput.trim()

        // 1. geo:37.5704,126.9922
        geoRegex.find(text)?.let { return toValidLatLng(it.groupValues[1], it.groupValues[2]) }

        // 2. nmap://route/...?dlat=37.57&dlng=126.99 or lat=...&lng=...
        latLonParamRegex.find(text)?.let { return toValidLatLng(it.groupValues[1], it.groupValues[2]) }

        // 3. https://www.google.com/maps/@37.5704,126.9922,16z
        atCoordsRegex.find(text)?.let { return toValidLatLng(it.groupValues[1], it.groupValues[2]) }

        // 4. ?q=37.5704,126.9922 or ?destination=37.5704,126.9922
        queryCoordsRegex.find(text)?.let { return toValidLatLng(it.groupValues[1], it.groupValues[2]) }

        // 5. "37.5704, 126.9922"
        plainPairRegex.find(text)?.let { return toValidLatLng(it.groupValues[1], it.groupValues[2]) }

        return null
    }

    private fun toValidLatLng(latStr: String, lonStr: String): LatLng? {
        val lat = latStr.toDoubleOrNull() ?: return null
        val lon = lonStr.toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return LatLng(latitude = lat, longitude = lon)
    }
}
