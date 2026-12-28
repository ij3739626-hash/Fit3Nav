package com.example.fit3nav.search

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceSearchClientTest {

    @Test
    fun `maps nominatim results and skips invalid coordinates`() {
        val client = PlaceSearchClient()
        val items = listOf(
            NominatimPlaceDto(
                lat = "37.497952",
                lon = "127.027619",
                name = "강남역",
                displayName = "강남역, 강남대로, 서초구, 서울특별시, 대한민국"
            ),
            NominatimPlaceDto(
                lat = "invalid",
                lon = "127.0",
                name = "잘못된 결과",
                displayName = "무시됨"
            ),
            NominatimPlaceDto(
                lat = "37.579617",
                lon = "126.977041",
                name = "",
                displayName = "경복궁, 사직로, 종로구, 서울특별시"
            )
        )

        val mapped = client.mapResults(items)
        assertEquals(2, mapped.size)
        assertEquals("강남역", mapped[0].name)
        assertEquals(37.497952, mapped[0].location.latitude, 0.0001)
        assertEquals("경복궁", mapped[1].name)
    }
}
