package com.secretworld.auto.core.platform

import android.car.Car
import android.car.VehicleGear
import android.car.VehiclePropertyIds
import android.car.drivingstate.CarUxRestrictions
import android.car.drivingstate.CarUxRestrictionsManager
import android.car.hardware.CarPropertyValue
import android.car.hardware.property.CarPropertyManager
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.secretworld.auto.domain.DrivingLimits
import com.secretworld.auto.domain.DrivingSignals
import com.secretworld.auto.domain.VehicleState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * El vehículo de verdad en Android Automotive: la posición, del GPS
 * ([DeviceVehicleSource]); la velocidad y la marcha, del propio coche; y si se
 * está conduciendo, de las **restricciones de interfaz** del sistema.
 *
 * Por la vía estándar de AAOS y no por el Vehicle SDK de Pleos: el de terceros
 * (2.3.x) no da ni velocidad —su aviso se retiró en la 2.3.1— ni marcha. Y las
 * restricciones son además la señal que piden las normas de distracción: es el
 * sistema quien decide cuándo la interfaz debe simplificarse, no la app.
 *
 * Lo que falte se sustituye por lo siguiente: sin restricciones, la marcha; sin
 * marcha, la velocidad del GPS. Sin el permiso de velocidad, la del GPS.
 */
class CarVehicleSource(
    private val context: Context,
    private val position: DeviceVehicleSource,
    scope: CoroutineScope,
) : VehicleSource {

    /** Si el sistema pide una interfaz para conducir. `null` hasta saberlo. */
    private val restricted = MutableStateFlow<Boolean?>(null)
    private val limits = MutableStateFlow<DrivingLimits?>(null)
    private val speed = MutableStateFlow<Double?>(null)
    private val gear = MutableStateFlow<Int?>(null)

    override val state: StateFlow<VehicleState> =
        combine(position.state, restricted, speed, gear, limits) { here, driving, carSpeed, carGear, active ->
            val parked = DrivingSignals.parked(driving, carGear?.let { it == VehicleGear.GEAR_PARK }, here.parked)
            here.copy(speedMetersPerSecond = carSpeed ?: here.speedMetersPerSecond, parked = parked, limits = active)
        }.stateIn(scope, SharingStarted.Eagerly, position.state.value)

    private var car: Car? = null
    private var ux: CarUxRestrictionsManager? = null
    private var properties: CarPropertyManager? = null
    private var listeningSpeed = false

    /** Lo último que se dijo en el registro, para no repetirlo en cada arranque. */
    private var reported: String? = null

    private val onRestrictions = CarUxRestrictionsManager.OnUxRestrictionsChangedListener(::publish)

    private val onProperty = object : CarPropertyManager.CarPropertyEventCallback {
        override fun onChangeEvent(value: CarPropertyValue<*>) {
            when (value.propertyId) {
                VehiclePropertyIds.PERF_VEHICLE_SPEED -> (value.value as? Float)?.let { speed.value = it.toDouble().coerceAtLeast(0.0) }
                VehiclePropertyIds.GEAR_SELECTION -> (value.value as? Int)?.let { gear.value = it }
            }
        }

        override fun onErrorEvent(propertyId: Int, zone: Int) {
            Log.w(TAG, "el coche no da la propiedad $propertyId")
        }
    }

    /** Se conecta al servicio del coche y empieza a escuchar. Se puede repetir: al concederse un permiso, recoge lo nuevo. */
    fun start() {
        position.start()
        val connected = car ?: runCatching { Car.createCar(context) }
            .onFailure { Log.w(TAG, "sin servicio del coche: posición y velocidad del GPS", it) }
            .getOrNull()
            ?.also { car = it }
            ?: return
        if (ux == null) {
            ux = (runCatching { connected.getCarManager(Car.CAR_UX_RESTRICTION_SERVICE) }.getOrNull() as? CarUxRestrictionsManager)?.also { manager ->
                manager.registerListener(onRestrictions)
                runCatching { manager.currentCarUxRestrictions }.getOrNull()?.let(::publish)
            }
        }
        val props = properties
            ?: (runCatching { connected.getCarManager(Car.PROPERTY_SERVICE) }.getOrNull() as? CarPropertyManager)?.also { manager ->
                properties = manager
                // La marcha, con un permiso normal: se concede al instalar.
                listen(manager, VehiclePropertyIds.GEAR_SELECTION, CarPropertyManager.SENSOR_RATE_ONCHANGE)
            }
            ?: return
        // La velocidad pide permiso en tiempo de ejecución: solo si ya se ha concedido.
        if (!listeningSpeed && context.checkSelfPermission(SPEED_PERMISSION) == PackageManager.PERMISSION_GRANTED) {
            listeningSpeed = listen(props, VehiclePropertyIds.PERF_VEHICLE_SPEED, CarPropertyManager.SENSOR_RATE_NORMAL)
        }
        val now = "restricciones: ${ux != null} · velocidad: $listeningSpeed"
        if (now != reported) Log.i(TAG, "coche conectado · $now")
        reported = now
    }

    fun stop() {
        position.stop()
        runCatching { ux?.unregisterListener() }
        runCatching { properties?.unregisterCallback(onProperty) }
        runCatching { car?.disconnect() }
        ux = null
        properties = null
        listeningSpeed = false
        car = null
    }

    private fun listen(manager: CarPropertyManager, property: Int, rate: Float): Boolean =
        runCatching { manager.registerCallback(onProperty, property, rate) }
            .onFailure { Log.w(TAG, "no se puede escuchar la propiedad $property", it) }
            .getOrDefault(false)

    private fun publish(restrictions: CarUxRestrictions) {
        val driving = restrictions.isRequiresDistractionOptimization
        val active = restrictions.activeRestrictions
        fun on(flag: Int) = driving && active and flag != 0
        val now = DrivingLimits(
            noFiltering = on(CarUxRestrictions.UX_RESTRICTIONS_NO_FILTERING),
            noSetup = on(CarUxRestrictions.UX_RESTRICTIONS_NO_SETUP),
            limitContent = on(CarUxRestrictions.UX_RESTRICTIONS_LIMIT_CONTENT),
            limitStringLength = on(CarUxRestrictions.UX_RESTRICTIONS_LIMIT_STRING_LENGTH),
            noKeyboard = on(CarUxRestrictions.UX_RESTRICTIONS_NO_KEYBOARD),
            noVoiceTranscription = on(CarUxRestrictions.UX_RESTRICTIONS_NO_VOICE_TRANSCRIPTION),
        )
        if (restricted.value != driving || limits.value != now) {
            Log.i(TAG, if (driving) "conduciendo: interfaz simplificada · restricciones $active" else "detenido: interfaz completa")
        }
        limits.value = now
        restricted.value = driving
    }

    companion object {
        private const val TAG = "SWVehicle"

        /** El permiso de la velocidad: de tiempo de ejecución, hay que pedirlo. */
        const val SPEED_PERMISSION = "android.car.permission.CAR_SPEED"

        /** Si esto es Android Automotive con su servicio del coche. En un móvil, no. */
        fun available(context: Context): Boolean =
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE) &&
                runCatching { Class.forName("android.car.Car") }.isSuccess
    }
}
