package com.secretworld.auto.feature.car

import android.Manifest
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.ParkedOnlyOnClickListener
import androidx.car.app.model.Template

/**
 * Sin ubicación no hay nada que contar: se pide antes de nada. El diálogo sale
 * en el móvil, así que solo se ofrece aparcado.
 */
class PermissionScreen(
    carContext: CarContext,
    private val onGranted: () -> Unit,
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val allow = Action.Builder()
            .setTitle(carContext.getString(R.string.car_allow))
            .setOnClickListener(ParkedOnlyOnClickListener.create(::ask))
            .build()
        return MessageTemplate.Builder(carContext.getString(R.string.car_location_needed))
            .setTitle(carContext.getString(R.string.car_title))
            .setHeaderAction(Action.APP_ICON)
            .addAction(allow)
            .build()
    }

    private fun ask() {
        carContext.requestPermissions(LOCATION) { granted, _ ->
            if (granted.isNotEmpty()) onGranted()
        }
    }

    companion object {
        val LOCATION = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}
