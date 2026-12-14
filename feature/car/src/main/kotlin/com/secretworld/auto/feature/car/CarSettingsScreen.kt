package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.model.Toggle

/**
 * Los ajustes que tiene sentido tocar en el coche: lo que se oye mientras se
 * conduce. Son los mismos que en el teléfono ([CarSettings]); el idioma y la
 * descarga de Gemma 4 se quedan en el teléfono.
 */
internal class CarSettingsScreen(carContext: CarContext) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val passing = CarSettings.passingCues(carContext).value
        val understanding = CarSettings.understanding(carContext).value
        val list = ItemList.Builder()
            .addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_settings_passing))
                    .addText(carContext.getString(R.string.car_settings_passing_detail))
                    .setToggle(
                        Toggle.Builder { on ->
                            CarSettings.setPassingCues(carContext, on)
                            invalidate()
                        }.setChecked(passing).build(),
                    )
                    .build(),
            )
            .addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_settings_understanding))
                    .addText(carContext.getString(R.string.car_settings_understanding_detail))
                    .setToggle(
                        Toggle.Builder { on ->
                            CarSettings.setUnderstanding(carContext, on)
                            invalidate()
                        }.setChecked(understanding).build(),
                    )
                    .build(),
            )
        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_settings))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}
