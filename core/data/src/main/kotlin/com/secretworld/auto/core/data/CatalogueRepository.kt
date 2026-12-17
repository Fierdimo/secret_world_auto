package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.NarrationTextSource
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.PlaceKinds
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * De dónde salen los lugares.
 *
 * La regla que gobierna esta clase: **nunca dejar la pantalla vacía**. Un coche
 * pierde cobertura en túneles, en montaña y en garajes, y una app de viaje que se
 * queda en blanco justo donde el usuario está viajando no sirve. Por eso, ante
 * cualquier fallo, se cae al catálogo de respaldo y **se dice** —degradar en
 * silencio sería peor (misma regla que SPEC RF-2.6).
 */
class CatalogueRepository(
    private val api: SecretWorldApi,
    /**
     * Lugares reales alrededor, de Wikipedia, con su texto. Se **suman** al
     * catálogo editorial: sin ellos una ciudad tiene tres fichas y poco que ver.
     */
    private val wikipedia: WikipediaPlaces? = null,
    /** Lo consultado, por zona, para cuando no hay cobertura. */
    private val cache: PlaceCache? = null,
    /**
     * Si quien pregunta solo narra fichas en su idioma. Entonces una en inglés no
     * puede quitar de en medio la de Wikipedia en español: se quedaba sin ninguna.
     */
    private val ownLanguageOnly: Boolean = false,
    /**
     * Todo lo que tiene Secret World en la zona, en el idioma de quien mira y lo
     * más visto primero: el teléfono y el coche de Android Auto. Pleos pide solo lo más cercano.
     */
    private val everything: Boolean = false,
    /**
     * Quien pregunta se mueve. Con [everything] son hasta 1,6 MB cada vez: lo de
     * Secret World se pide desde el centro de su cuadrícula, de unos 5 km, y
     * mientras no se sale de ella vale lo ya guardado.
     */
    private val moving: Boolean = false,
) : NarrationTextSource {

    /**
     * Qué origen sirvió los últimos datos, para que la interfaz pueda ser honesta.
     *
     * [POI] significa que no hubo catálogo y lo que hay viene de Wikipedia.
     */
    enum class Source { LIVE, FALLBACK, POI }

    data class Result(
        val places: List<Place>,
        val source: Source,
        val failure: String? = null,
        /**
         * Los ids en el orden en que dio los suyos Wikipedia: con `famous`, del más
         * conocido al menos. Lo que también tiene Secret World va con su ficha.
         */
        val ranking: List<String> = emptyList(),
        /** Los ids de Secret World, del más visto al menos, si se pidió todo. */
        val editorial: List<String> = emptyList(),
    ) {
        /**
         * Solo lo que de verdad está por [position]: sin red y sin nada guardado, el
         * catálogo contesta con su respaldo, que es Roma, y en Cartagena no son
         * sitios cercanos.
         */
        fun around(position: Coordinates, meters: Double = NEAR_ENOUGH_METERS): List<Place> = places.filter { position.distanceTo(it.position) <= meters }
    }

    private val texts = mutableMapOf<String, String>()
    private var lastKey: String? = null
    private var lastResult: Result? = null

    /**
     * @param early lo que va llegando, para enseñar algo mientras: lo de Wikipedia y,
     * si el catálogo ocupa varias páginas, la primera.
     */
    suspend fun nearby(
        position: Coordinates,
        radiusKm: Int = DEFAULT_RADIUS_KM,
        language: VoiceLanguage = VoiceLanguage.ENGLISH,
        early: ((Result) -> Unit)? = null,
    ): Result = coroutineScope {
        // Redondear la clave evita repetir la llamada cada vez que el coche avanza
        // unos metros, que es constantemente.
        val key = "%.2f,%.2f,%d,%s".format(position.latitude, position.longitude, radiusKm, language.code)
        lastResult?.takeIf { key == lastKey }?.let { return@coroutineScope it }

        // Fuera del hilo de la pantalla: son cientos de textos que leer y limpiar.
        val first = CompletableDeferred<List<Place>?>()
        val asked = async(Dispatchers.IO) { catalogue(position, radiusKm, language) { first.complete(it) } }
        asked.invokeOnCompletion { first.complete(null) }
        val around = wikipedia?.let { withContext(Dispatchers.IO) { aroundWikipedia(it, position, radiusKm, language) } }
        if (early != null && around != null && around.places.isNotEmpty() && !first.isCompleted) {
            early(merge(fallback("el catálogo no ha llegado"), around, position, radiusKm, language))
        }
        val page = first.await()?.takeIf { it.isNotEmpty() }
        if (early != null && page != null && !asked.isCompleted) {
            early(Result(page, Source.LIVE).with(around, position, radiusKm, language))
        }
        val result = asked.await()
            .map { places -> if (places.isEmpty()) fallback("el catálogo no devolvió lugares utilizables aquí") else Result(places, Source.LIVE) }
            .getOrElse { error ->
                val reason = error.message ?: error::class.simpleName ?: "error de red"
                // Si se cortó a medias, vale lo que llegó.
                if (page != null) Result(page, Source.LIVE, reason) else fallback(reason)
            }
            .with(around, position, radiusKm, language)

        result.places.forEach { place -> place.summary?.let { texts[place.id] = it } }
        // El respaldo no se recuerda: si no, al volver la red se servía otra vez
        // él en vez de pedir el catálogo de verdad. Lo mismo si el catálogo falló.
        if (result.source != Source.FALLBACK && !(everything && result.failure != null)) {
            lastKey = key
            lastResult = result
        }
        result
    }

    /**
     * @param onFirst la primera página, si hay más. Se piden solo las que hacen
     * falta: casi todas las ciudades caben en una.
     */
    private suspend fun catalogue(
        position: Coordinates,
        radiusKm: Int,
        language: VoiceLanguage,
        onFirst: (List<Place>) -> Unit,
    ): kotlin.Result<List<Place>> {
        val center = if (moving) position.snapped() else position
        return cached(center, if (everything) "sworld-${radiusKm}km" else "catalogue", language) {
            withContext(Dispatchers.IO) {
                suspend fun page(number: Int) = api.placesNearby(
                    lang = language.code.takeIf { everything },
                    PlacesRequest(
                        page = number,
                        lat = center.latitude,
                        long = center.longitude,
                        perPage = if (everything) ALL_PER_PAGE else PlacesRequest.PER_PAGE,
                        maxRange = radiusKm,
                        lang = language.code,
                    ),
                )
                fun read(found: List<PlaceDto>) =
                    PlaceMapper.toDomain(if (everything) found.sortedByDescending { it.contentViews ?: 0 } else found, language).deduplicate()

                val start = page(1)
                val pages = if (everything) (((start.meta?.total ?: 0) + ALL_PER_PAGE - 1) / ALL_PER_PAGE).coerceAtMost(MAX_PAGES) else 1
                if (pages <= 1) return@withContext read(start.data)
                onFirst(read(start.data))
                val rest = coroutineScope { (2..pages).map { async { page(it).data } }.awaitAll().flatten() }
                read((start.data + rest).distinctBy { it.oid })
            }
        }
    }

    private fun Coordinates.snapped() = Coordinates(Math.round(latitude / GRID_DEGREES) * GRID_DEGREES, Math.round(longitude / GRID_DEGREES) * GRID_DEGREES)

    private fun Result.with(around: WikipediaPlaces.Around?, position: Coordinates, radiusKm: Int, language: VoiceLanguage): Result = when {
        around != null && around.places.isNotEmpty() -> merge(this, around, position, radiusKm, language)
        everything && source == Source.LIVE -> copy(editorial = places.map { it.id })
        else -> this
    }

    /** El respaldo es Roma y en inglés: en el coche, mejor que nada; el teléfono dice que no hay conexión. */
    private fun fallback(reason: String) =
        Result(if (everything) emptyList() else CuratedCatalogue.places.deduplicate(), Source.FALLBACK, reason)

    /**
     * Pasa por la caché de zona si la hay. Sin caché, la llamada tal cual, y
     * su fallo es el fallo.
     */
    private suspend fun cached(position: Coordinates, key: String, language: VoiceLanguage, fetch: suspend () -> List<Place>): kotlin.Result<List<Place>> {
        val store = cache ?: return runCatching { fetch() }
        var failure: Throwable? = null
        val places = store.around(position, key, language) {
            runCatching { fetch() }.onFailure { failure = it }.getOrThrow()
        }
        return if (places.isEmpty() && failure != null) kotlin.Result.failure(failure!!) else kotlin.Result.success(places)
    }

    /**
     * Suma lo de Wikipedia a lo del catálogo, sin repetir lo que ya está.
     *
     * Lo del catálogo va primero: es contenido editorial y es lo que el producto
     * vende. Si el catálogo no tenía nada de aquí —el respaldo es Roma, y el
     * coche puede estar en cualquier parte—, se queda solo Wikipedia y se dice.
     */
    private fun merge(catalogue: Result, around: WikipediaPlaces.Around, position: Coordinates, radiusKm: Int, language: VoiceLanguage): Result {
        val reach = if (everything) radiusKm * 1_000.0 else NEAR_ENOUGH_METERS
        val nearEnough = catalogue.places.filter { position.distanceTo(it.position) < reach }
        val known = nearEnough.filter { !PlaceKinds.isCityGuide(it) && (!ownLanguageOnly || it.contentLanguage == null || it.contentLanguage == language) }
        // Lo conocido que también tiene Secret World, con su ficha.
        val own = around.places.associate { wikiPlace -> wikiPlace.id to known.firstOrNull { samePlace(it, wikiPlace) }?.id }
        val extra = around.places
            .filter { own[it.id] == null }
            // Dos elementos de Wikidata pueden acabar en artículos con el mismo
            // título (la Domus Aurea salía dos veces): se queda el más cercano.
            .sortedBy { position.distanceTo(it.position) }
            .distinctBy { it.name.lowercase().trim() }
            // El catálogo trae ciudad; Wikipedia la sabe aparte. Que todos digan la misma.
            .map { if (it.city == null) it.copy(city = nearEnough.firstOrNull()?.city ?: around.city) else it }
        val merged = (nearEnough + extra).sortedBy { position.distanceTo(it.position) }
        val ranking = around.places.map { own[it.id] ?: it.id }.distinct()
        val editorial = if (everything) nearEnough.map { it.id } else emptyList()
        return if (nearEnough.isEmpty()) {
            Result(merged, Source.POI, catalogue.failure, ranking)
        } else {
            Result(merged, catalogue.source, catalogue.failure, ranking, editorial)
        }
    }

    private suspend fun aroundWikipedia(wiki: WikipediaPlaces, position: Coordinates, radiusKm: Int, language: VoiceLanguage): WikipediaPlaces.Around {
        suspend fun ask() = if (everything) wiki.around(position, language, radiusKm * 1_000) else wiki.around(position, language)
        val store = cache ?: return ask()
        // Wikipedia también por zona: la ciudad no se mueve de sitio.
        // "wikidata": los de antes, uno por Wikipedia, no se mezclan con los de ahora.
        val places = store.around(position, if (everything) "${wiki.cacheKey}-${radiusKm}km" else wiki.cacheKey, language) { ask().places }
        return WikipediaPlaces.Around(places, places.firstNotNullOfOrNull { it.city })
    }

    /**
     * El mismo sitio: uno lleva el nombre del otro y están juntos. De un nombre
     * de palabras cortas no queda nada al normalizar, y lo vacío está en todo:
     * «Big Ben» quitaba Londres entero. Esos, solo si se llaman igual.
     */
    private fun samePlace(a: Place, b: Place): Boolean {
        val one = normalise(a.name)
        val other = normalise(b.name)
        if (one.isEmpty() || other.isEmpty()) return a.name.trim().equals(b.name.trim(), ignoreCase = true)
        return (" $one ".contains(" $other ") || " $other ".contains(" $one ")) && a.position.distanceTo(b.position) < SAME_PLACE_METERS
    }

    private fun normalise(name: String): String =
        name.lowercase().filter { it.isLetterOrDigit() || it == ' ' }.split(' ').filter { it.length > 3 }.joinToString(" ")

    /**
     * El catálogo tiene **varias fichas del mismo monumento** —el Coliseo aparece
     * más de una vez con textos distintos—, algo natural en un catálogo editorial
     * y desastroso en una lista de coche: el conductor ve "Colosseum" dos veces y
     * cree que la app está rota.
     *
     * Se queda la primera de cada nombre, que es la más cercana porque el API
     * ordena por distancia.
     */
    private fun List<Place>.deduplicate(): List<Place> =
        distinctBy { it.name.lowercase().trim().replace(ARTICLE, "") }

    /**
     * El texto de narración es el mismo que muestra la ficha. Que sean el mismo no
     * es pereza: si lo que se oye y lo que se lee difieren, el usuario cree que la
     * app se ha equivocado.
     */
    override fun textFor(place: Place, language: VoiceLanguage): String? =
        place.summary ?: texts[place.id]

    private companion object {
        const val DEFAULT_RADIUS_KM = 25
        /** El servidor no comprime: las 219 de Roma son 1,2 MB, y de cien en cien se ve algo en la mitad de tiempo. */
        const val ALL_PER_PAGE = 100
        const val MAX_PAGES = 3
        const val GRID_DEGREES = 0.05
        /** «El Big Ben» y «Big Ben» son el mismo. */
        val ARTICLE = Regex("^(el|la|los|las|il|lo|i|gli|le|the) |^l['’]")
        /** Más lejos que esto, un lugar no es "de alrededor" para nadie. */
        const val NEAR_ENOUGH_METERS = 50_000.0
        /** Las coordenadas del catálogo no son exactas. */
        const val SAME_PLACE_METERS = 1_500.0
    }
}
