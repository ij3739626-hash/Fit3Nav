package com.example.fit3nav.route.osrm

import com.example.fit3nav.route.TurnDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class OsrmStepMappingTest {

    @Test
    fun `pairs step distance with next maneuver direction and location`() {
        val provider = OsrmRouteProvider()
        val rawSteps = listOf(
            OsrmStep(
                distance = 120.4,
                duration = 90.0,
                name = "성북로",
                maneuver = OsrmManeuver(type = "depart", modifier = "straight", location = listOf(127.01, 37.58))
            ),
            OsrmStep(
                distance = 340.0,
                duration = 250.0,
                name = "종로",
                maneuver = OsrmManeuver(type = "turn", modifier = "left", location = listOf(127.02, 37.59))
            ),
            OsrmStep(
                distance = 0.0,
                duration = 0.0,
                name = "",
                maneuver = OsrmManeuver(type = "arrive", modifier = null, location = listOf(127.03, 37.60))
            )
        )

        val mapped = provider.mapSteps(rawSteps)
        assertEquals(3, mapped.size)

        // 첫 번째 안내: 120m 이동 후 다음 회전(좌회전, 종로)
        assertEquals(120, mapped[0].distanceMeters)
        assertEquals(TurnDirection.LEFT, mapped[0].direction)
        assertEquals("종로", mapped[0].roadName)
        assertEquals(37.59, mapped[0].maneuverLocation!!.latitude, 0.0001)
        assertEquals(127.02, mapped[0].maneuverLocation!!.longitude, 0.0001)

        // 두 번째 안내: 340m 이동 후 도착
        assertEquals(340, mapped[1].distanceMeters)
        assertEquals(TurnDirection.ARRIVE, mapped[1].direction)
        assertEquals("종로", mapped[1].roadName)

        // 마지막 안내: 도착 완료
        assertEquals(0, mapped[2].distanceMeters)
        assertEquals(TurnDirection.ARRIVE, mapped[2].direction)
    }
}
