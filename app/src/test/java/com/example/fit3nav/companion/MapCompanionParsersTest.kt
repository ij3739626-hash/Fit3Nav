package com.example.fit3nav.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapCompanionParsersTest {

    @Test
    fun `parses geo uri, google maps url, naver url, and plain coordinates`() {
        val geo = MapShareParser.parseDestination("geo:37.5704,126.9922?q=종로3가")
        assertNotNull(geo)
        assertEquals(37.5704, geo!!.latitude, 0.0001)
        assertEquals(126.9922, geo.longitude, 0.0001)

        val google = MapShareParser.parseDestination("https://www.google.com/maps/@37.4979,127.0276,17z")
        assertNotNull(google)
        assertEquals(37.4979, google!!.latitude, 0.0001)
        assertEquals(127.0276, google.longitude, 0.0001)

        val naver = MapShareParser.parseDestination("nmap://route/walk?dlat=37.5796&dlng=126.9770&dname=경복궁")
        assertNotNull(naver)
        assertEquals(37.5796, naver!!.latitude, 0.0001)
        assertEquals(126.9770, naver.longitude, 0.0001)

        val plain = MapShareParser.parseDestination("37.5665, 126.9780")
        assertNotNull(plain)
        assertEquals(37.5665, plain!!.latitude, 0.0001)
        assertEquals(126.9780, plain.longitude, 0.0001)

        assertNull(MapShareParser.parseDestination("강남역 출구 앞에서 만나요"))
    }

    @Test
    fun `formats supported map app notifications and suppresses duplicates`() {
        val parser = MapNotificationMirrorParser()

        assertTrue(parser.isSupportedMapApp(MapNotificationMirrorParser.PKG_NAVER_MAP))
        assertFalse(parser.isSupportedMapApp("com.example.other"))

        val text = parser.parseToFit3Text(
            packageName = MapNotificationMirrorParser.PKG_NAVER_MAP,
            title = "120m 앞 좌회전",
            body = "세종대로 방면 · 14:25 도착"
        )
        assertNotNull(text)
        assertEquals("↰ 120m 앞 좌회전", text!!.title)
        assertEquals("세종대로 방면 · 14:25 도착 · 네이버지도", text.body)

        assertTrue(parser.shouldForwardAlert(text, nowMs = 10_000L))
        assertFalse(parser.shouldForwardAlert(text, nowMs = 15_000L)) // 동일 문구 중복 차단

        val nextTurn = parser.parseToFit3Text(
            packageName = MapNotificationMirrorParser.PKG_NAVER_MAP,
            title = "50m 앞 우회전",
            body = "종로 방면 · 14:26 도착"
        )!!
        assertFalse(parser.shouldForwardAlert(nextTurn, nowMs = 12_000L)) // 최소 간격 차단
        assertTrue(parser.shouldForwardAlert(nextTurn, nowMs = 16_000L))
    }
}
