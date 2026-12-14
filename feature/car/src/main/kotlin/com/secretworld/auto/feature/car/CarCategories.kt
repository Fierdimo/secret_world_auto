package com.secretworld.auto.feature.car

import androidx.annotation.DrawableRes
import com.secretworld.auto.domain.VoiceLanguage

/**
 * Lo que se puede buscar además de los sitios de Secret World: los mismos
 * atajos que Pleos, con la categoría del buscador de OpenStreetMap.
 */
enum class CarCategory(
    val id: String,
    @param:DrawableRes val icon: Int,
    /** Cómo se dice y se busca: «restaurantes». */
    val words: (VoiceLanguage) -> String,
) {
    RESTAURANT("restaurant", R.drawable.ic_car_cat_restaurant, { l -> l.say(en = "restaurants", es = "restaurantes", it = "ristoranti") }),
    FUEL("gas_station", R.drawable.ic_car_cat_fuel, { l -> l.say(en = "fuel", es = "gasolina", it = "benzina") }),
    PARKING("parking_lot", R.drawable.ic_car_cat_parking, { l -> l.say(en = "parking", es = "parqueaderos", it = "parcheggi") }),
    HOTEL("hotel", R.drawable.ic_car_cat_hotel, { l -> l.say(en = "hotels", es = "hoteles", it = "hotel") }),
    PHARMACY("pharmacy", R.drawable.ic_car_cat_pharmacy, { l -> l.say(en = "pharmacies", es = "farmacias", it = "farmacie") }),
    ATM("atm", R.drawable.ic_car_cat_atm, { l -> l.say(en = "ATMs", es = "cajeros", it = "bancomat") }),
    ;

    /** Para la pantalla: «Restaurantes». */
    fun title(language: VoiceLanguage): String = words(language).replaceFirstChar { it.uppercase() }

    companion object {
        fun of(id: String?): CarCategory? = entries.firstOrNull { it.id == id }
    }
}
