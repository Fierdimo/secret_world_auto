package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Bounds
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.PlaceSearch
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.roundToInt

/**
 * Lo que se consultó una vez, guardado por zona para cuando no hay cobertura.
 *
 * Un coche pierde la red en túneles, en la montaña y en media Colombia. Los
 * sitios no cambian de sitio: lo que se trajo de Wikipedia o del buscador hace
 * una hora sigue valiendo, y vale más que un "sin conexión". Cada respuesta se
 * guarda por **celda** —un cuadrado de unos 2 km— y consulta, y se sirve desde
 * disco si la red falla o si es reciente.
 *
 * Es una parte de la zona sin conexión ([OfflineZones]): el mapa y las fotos se
 * guardan aparte. Las rutas, no: las calcula el navegador del vehículo.
 */
class PlaceCache(root: File) {

    private val dir = File(root, "places").apply { mkdirs() }

    /**
     * Devuelve lo guardado para esta zona y consulta si es reciente; si no,
     * pide a [fetch] y guarda. Si [fetch] falla o devuelve vacío, lo guardado
     * aunque sea viejo: mejor un sitio de la semana pasada que ninguno.
     */
    suspend fun around(
        position: Coordinates,
        key: String,
        language: VoiceLanguage,
        fetch: suspend () -> List<Place>,
    ): List<Place> {
        val file = File(dir, "${cell(position)}_${language.code}_${key.slug()}.json")
        val stored = read(file)
        // Reciente y pedido desde cerca. La celda mide 2 km: lo pedido en una
        // esquina —junto al Coliseo— no es lo que hay en la otra —en Via del
        // Corso—, y servirlo una semana dejaba la lista clavada en otro sitio.
        val fresh = System.currentTimeMillis() - file.lastModified() < FRESH_MS
        val near = stored?.from?.let { position.distanceTo(it) <= SAME_SPOT_M } == true
        if (stored != null && fresh && near) return stored.places

        val fetched = runCatching { fetch() }.getOrDefault(emptyList())
        if (fetched.isNotEmpty()) {
            write(file, fetched, position)
            return fetched
        }
        return stored?.places ?: nearest(position, key, language)
    }

    /**
     * Sin red y sin nada de esta celda, lo guardado en la más cercana, hasta a
     * unos 6 km: una zona sin conexión ([OfflineZones]) mide 5 km y sus sitios
     * se guardaron desde un solo punto.
     */
    private fun nearest(position: Coordinates, key: String, language: VoiceLanguage): List<Place> {
        val (lat, lon) = cellOf(position)
        val suffix = "_${language.code}_${key.slug()}.json"
        return (dir.listFiles()?.asList() ?: emptyList())
            .filter { it.name.endsWith(suffix) }
            .mapNotNull { file ->
                val parts = file.name.removeSuffix(suffix).split('_')
                val cLat = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                val cLon = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
                val away = maxOf(kotlin.math.abs(cLat - lat), kotlin.math.abs(cLon - lon))
                if (away > NEIGHBOUR_CELLS) null else away to file
            }
            .sortedBy { it.first }
            .firstNotNullOfOrNull { (_, file) -> read(file)?.places?.takeIf { it.isNotEmpty() } }
            ?: emptyList()
    }

    /** Un [PlaceSearch] que pasa por aquí. */
    fun caching(delegate: PlaceSearch, language: VoiceLanguage): PlaceSearch = object : PlaceSearch {
        override suspend fun search(query: String, near: Coordinates, limit: Int, category: String?, within: Bounds?): List<Place> =
            // El tamaño del área va en la clave: con el radio de acción a 10 km se
            // devolvía lo guardado con 3, y ampliarlo no traía nada nuevo.
            // «q2»: desde que se guarda lo que se sabe de cada sitio; lo de antes no lo traía.
            around(near, "q2:${category ?: query.lowercase().trim()}${within?.let { ":zona${(it.sizeMeters / 1000).roundToInt()}km" }.orEmpty()}", language) {
                delegate.search(query, near, limit, category, within)
            }
                // También lo guardado: una semana de caché podía conservar resultados de otro continente.
                // (findByName no se guarda: se delega tal cual, ver abajo.)
                .filter { near.distanceTo(it.position) <= PlaceSearch.MAX_DISTANCE_M }
                .take(limit)

        override suspend fun findByName(name: String, near: Coordinates, within: Bounds?): List<Place> =
            delegate.findByName(name, near, within)
    }

    /** Lo guardado y desde dónde se pidió. Lo de antes no lo decía: se vuelve a pedir en cuanto hay red. */
    private class Stored(val places: List<Place>, val from: Coordinates?)

    private fun read(file: File): Stored? = runCatching {
        if (!file.isFile) return null
        val text = file.readText()
        runCatching { json.decodeFromString(StoredQuery.serializer(), text) }
            .map { Stored(it.places.map(StoredPlace::toPlace), Coordinates(it.lat, it.lon)) }
            .getOrElse { Stored(json.decodeFromString(ListSerializer(StoredPlace.serializer()), text).map { it.toPlace() }, null) }
    }.getOrNull()

    private fun write(file: File, places: List<Place>, from: Coordinates) {
        runCatching {
            file.writeText(json.encodeToString(StoredQuery.serializer(), StoredQuery(from.latitude, from.longitude, places.map { StoredPlace.of(it) })))
        }
    }

    @Serializable
    private data class StoredQuery(val lat: Double, val lon: Double, val places: List<StoredPlace>)

    /** Celda de ~2 km: dos decimales de grado son ~1,1 km; se redondea a 0,02. */
    private fun cell(position: Coordinates): String {
        val (lat, lon) = cellOf(position)
        return "${lat}_$lon"
    }

    private fun cellOf(position: Coordinates): Pair<Int, Int> =
        (position.latitude / CELL_DEGREES).roundToInt() to (position.longitude / CELL_DEGREES).roundToInt()

    private fun String.slug(): String = map { if (it.isLetterOrDigit()) it else '_' }.joinToString("").take(60)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val CELL_DEGREES = 0.02
        /** Hasta cuántas celdas de distancia se busca lo guardado sin red: ~6 km. */
        const val NEIGHBOUR_CELLS = 3
        /** Una semana: los sitios no se mueven, los restaurantes a veces cierran. */
        const val FRESH_MS = 7L * 24 * 3600 * 1000
        /** Hasta aquí lo pedido sirve como si se pidiera desde donde se está. */
        const val SAME_SPOT_M = 500.0
    }
}

/** La ficha como se guarda. Es el [Place] entero; el dominio no serializa. */
@Serializable
internal data class StoredPlace(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val narrationSeconds: Int,
    val languages: List<String>,
    val city: String? = null,
    val imageUrl: String? = null,
    val summary: String? = null,
    val contentLanguage: String? = null,
    val kind: String? = null,
    val address: String? = null,
    val tags: Map<String, String> = emptyMap(),
) {
    fun toPlace() = Place(
        id = id,
        name = name,
        position = Coordinates(lat, lon),
        narrationSeconds = narrationSeconds,
        languages = languages.mapNotNull { VoiceLanguage.fromTag(it) }.toSet(),
        city = city,
        imageUrl = imageUrl,
        summary = summary,
        contentLanguage = contentLanguage?.let { VoiceLanguage.fromTag(it) },
        kind = kind,
        address = address,
        tags = tags,
    )

    companion object {
        fun of(place: Place) = StoredPlace(
            id = place.id,
            name = place.name,
            lat = place.position.latitude,
            lon = place.position.longitude,
            narrationSeconds = place.narrationSeconds,
            languages = place.languages.map { it.code },
            city = place.city,
            imageUrl = place.imageUrl,
            summary = place.summary,
            contentLanguage = place.contentLanguage?.code,
            kind = place.kind,
            address = place.address,
            tags = place.tags,
        )
    }
}
