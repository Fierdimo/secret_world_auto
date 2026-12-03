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

    private val here = Coordinates(10.42, -75.55)

    @Test
    fun `detenido no se restringe nada, aunque el coche diga algo`() {
        val state = VehicleState(here, null, 0.0, parked = true, limits = DrivingLimits.ALL)
        assertEquals(DrivingLimits.NONE, state.activeLimits)
    }

    @Test
    fun `en marcha, lo que diga el coche`() {
        val europe = DrivingLimits.NONE.copy(noSetup = true, limitContent = true)
        val state = VehicleState(here, null, 15.0, parked = false, limits = europe)
        assertEquals(europe, state.activeLimits)
        assertEquals(DrivingLimits.LIMITED_ITEMS, state.activeLimits.maxItems)
    }

    @Test
    fun `en marcha sin saber nada del coche, todo restringido`() {
        val state = VehicleState(here, null, 15.0, parked = false, limits = null)
        assertEquals(DrivingLimits.ALL, state.activeLimits)
    }
}
