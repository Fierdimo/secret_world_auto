package com.secretworld.auto.domain

/**
 * Lo que se sabe de un sitio buscado en otra zona, donde la distancia al coche
 * no dice nada. OpenStreetMap no tiene valoraciones: lo que hay son estrellas en
 * algún hotel, la cocina de la mitad de los restaurantes y, en los que llevan
 * tiempo abiertos, su web y su teléfono.
 */
object PlaceFacts {

    /** Cuánto se sabe de él: lo establecido suele estar mejor descrito. */
    fun known(place: Place): Int {
        val tags = place.tags
        return (if (stars(place) != null) 3 else 0) + KNOWN.count { key -> tags.keys.any { it == key || it == "contact:$key" } }
    }

    /** Lo mejor descrito primero; a igualdad, lo más cerca de [center]. */
    fun ranked(places: List<Place>, center: Coordinates): List<Place> =
        places.sortedWith(compareByDescending<Place> { known(it) }.thenBy { center.distanceTo(it.position) })

    /** Lo que se dice de él en una línea: «4 estrellas», «Mariscos», «Con piscina». Vacío si no se sabe nada. */
    fun describe(place: Place, language: VoiceLanguage): List<String> = buildList {
        stars(place)?.let { add(language.say(en = if (it == 1) "1 star" else "$it stars", es = if (it == 1) "1 estrella" else "$it estrellas", it = if (it == 1) "1 stella" else "$it stelle")) }
        place.tags["cuisine"]?.split(';')?.map { it.trim().lowercase() }?.firstNotNullOfOrNull { CUISINES[it] }?.let { (en, es, it) -> add(language.say(en = en, es = es, it = it)) }
        if (place.tags["swimming_pool"] == "yes") add(language.say(en = "With pool", es = "Con piscina", it = "Con piscina"))
    }

    /**
     * Lo mismo, para decirlo: «de 4 estrellas, de mariscos y con piscina».
     * Nulo si no se sabe nada.
     */
    fun spoken(place: Place, language: VoiceLanguage): String? {
        val facts = describe(place, language).map { it.lowercase() }.ifEmpty { return null }
        val parts = facts.map { fact ->
            when {
                language != VoiceLanguage.SPANISH -> fact
                fact.startsWith("con ") -> fact
                else -> "de $fact"
            }
        }
        val and = language.say(en = "and", es = "y", it = "e")
        return if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " $and " + parts.last()
    }

    private fun stars(place: Place): Int? = place.tags["stars"]?.takeWhile(Char::isDigit)?.toIntOrNull()?.takeIf { it in 1..5 }

    private val KNOWN = listOf("website", "phone", "opening_hours", "cuisine", "email")

    /** Las cocinas más corrientes, en los tres idiomas; las demás no se dicen. */
    private val CUISINES = mapOf(
        "seafood" to Triple("Seafood", "Mariscos", "Pesce"),
        "fish" to Triple("Fish", "Pescado", "Pesce"),
        "pizza" to Triple("Pizza", "Pizza", "Pizza"),
        "italian" to Triple("Italian food", "Comida italiana", "Cucina italiana"),
        "regional" to Triple("Local food", "Comida típica", "Cucina tipica"),
        "colombian" to Triple("Colombian food", "Comida colombiana", "Cucina colombiana"),
        "local" to Triple("Local food", "Comida típica", "Cucina tipica"),
        "international" to Triple("International food", "Comida internacional", "Cucina internazionale"),
        "burger" to Triple("Burgers", "Hamburguesas", "Hamburger"),
        "steak_house" to Triple("Steakhouse", "Carnes", "Carne"),
        "sushi" to Triple("Sushi", "Sushi", "Sushi"),
        "japanese" to Triple("Japanese food", "Comida japonesa", "Cucina giapponese"),
        "chinese" to Triple("Chinese food", "Comida china", "Cucina cinese"),
        "mexican" to Triple("Mexican food", "Comida mexicana", "Cucina messicana"),
        "peruvian" to Triple("Peruvian food", "Comida peruana", "Cucina peruviana"),
        "spanish" to Triple("Spanish food", "Comida española", "Cucina spagnola"),
        "french" to Triple("French food", "Comida francesa", "Cucina francese"),
        "arab" to Triple("Middle Eastern food", "Comida árabe", "Cucina araba"),
        "lebanese" to Triple("Lebanese food", "Comida libanesa", "Cucina libanese"),
        "vegetarian" to Triple("Vegetarian food", "Comida vegetariana", "Cucina vegetariana"),
        "vegan" to Triple("Vegan food", "Comida vegana", "Cucina vegana"),
        "chicken" to Triple("Chicken", "Pollo", "Pollo"),
        "coffee_shop" to Triple("Coffee", "Café", "Caffè"),
        "ice_cream" to Triple("Ice cream", "Helados", "Gelato"),
        "sandwich" to Triple("Sandwiches", "Sándwiches", "Panini"),
        "mediterranean" to Triple("Mediterranean food", "Comida mediterránea", "Cucina mediterranea"),
        "asian" to Triple("Asian food", "Comida asiática", "Cucina asiatica"),
        "thai" to Triple("Thai food", "Comida tailandesa", "Cucina thailandese"),
        "indian" to Triple("Indian food", "Comida india", "Cucina indiana"),
    )
}
