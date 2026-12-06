package com.flowdrop

import org.junit.Assert.assertEquals
import org.junit.Test

/** JVM unit tests for the dock pill layout rules. No device involved. */
class DockGeometryTest {

    @Test
    fun yInsideScreenIsUnchanged() {
        assertEquals(400, DockGeometry.clampY(400, 2000, 96, 12))
    }

    @Test
    fun yAboveTopIsClampedToMargin() {
        assertEquals(12, DockGeometry.clampY(-50, 2000, 96, 12))
    }

    @Test
    fun yBelowBottomIsClampedSoPillStaysOnScreen() {
        // Largest legal y is 2000 - 96 - 12 = 1892.
        assertEquals(1892, DockGeometry.clampY(5000, 2000, 96, 12))
    }

    @Test
    fun tinyScreenFallsBackToMargin() {
        assertEquals(12, DockGeometry.clampY(50, 90, 96, 12))
    }

    @Test
    fun initialYIsOneThirdDownAndOnScreen() {
        assertEquals(666, DockGeometry.initialY(2000, 96, 12))
    }
}
