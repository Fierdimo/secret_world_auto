package com.secretworld.auto.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class DrivingSignalsTest {

    @Test
    fun `manda lo que diga el sistema sobre la interfaz`() {
        assertEquals(false, DrivingSignals.parked(interfaceRestricted = true, inPark = true, gpsParked = true))
        assertEquals(true, DrivingSignals.parked(interfaceRestricted = false, inPark = false, gpsParked = false))
    }

    @Test
    fun `sin restricciones, la marcha`() {
        assertEquals(true, DrivingSignals.parked(interfaceRestricted = null, inPark = true, gpsParked = false))
        assertEquals(false, DrivingSignals.parked(interfaceRestricted = null, inPark = false, gpsParked = true))
    }

    @Test
    fun `sin nada del coche, el GPS`() {
        assertEquals(true, DrivingSignals.parked(interfaceRestricted = null, inPark = null, gpsParked = true))
        assertEquals(false, DrivingSignals.parked(interfaceRestricted = null, inPark = null, gpsParked = false))
    }
}
