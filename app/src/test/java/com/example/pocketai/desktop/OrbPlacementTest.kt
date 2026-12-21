package com.example.pocketai.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class OrbPlacementTest {
    @Test fun closeOnlyNearBottomCenter() {
        assertEquals(true, OrbPlacement.inCloseZone(450, 1800, 900, 1800, 160))
        assertEquals(false, OrbPlacement.inCloseZone(0, 1800, 900, 1800, 160))
        assertEquals(false, OrbPlacement.inCloseZone(450, 1700, 900, 1800, 160))
        assertEquals(false, OrbPlacement.inCloseZone(0, 0, 0, 0, 160))
    }

    @Test fun snapsToNearestSide() {
        assertEquals(0, OrbPlacement.from(49, 0, 100, 100).x(100))
        assertEquals(100, OrbPlacement.from(50, 0, 100, 100).x(100))
    }

    @Test fun preservesRelativePositionAfterRotation() {
        val position = OrbPlacement.from(90, 50, 100, 200)
        assertEquals(200, position.x(200))
        assertEquals(25, position.y(100))
    }

    @Test fun clampsDragAndHandlesWindowsSmallerThanAvatar() {
        assertEquals(0, OrbPlacement.from(0, -5, 10, 20).y(20))
        assertEquals(20, OrbPlacement.from(0, 30, 10, 20).y(20))
        val position = OrbPlacement.from(0, 0, 0, 0)
        assertEquals(0, position.x(-1))
        assertEquals(0, position.y(-1))
    }
}
