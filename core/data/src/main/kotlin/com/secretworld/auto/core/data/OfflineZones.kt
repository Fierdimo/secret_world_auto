package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.VoiceLanguage
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Qué zonas ya están guardadas para usarse sin conexión, y cuándo se guardaron.
 *
 * Una zona es un cuadrado de unos 5 km. La primera vez que se pasa por ella con
 * red, la app descarga lo que hará falta si la red se va: los sitios y sus
 * textos, sus fotos, las búsquedas rápidas y el mapa. Aquí se apunta para no
 * repetirlo en cada arranque, y se vuelve a hacer pasada una semana, como la
 * caché de sitios ([PlaceCache]).
 *
 * Por idioma: los textos y las búsquedas cambian con él.
 */
class OfflineZones(root: File, private val now: () -> Long = System::currentTimeMillis) {

    private val file = File(root, "offline-zones.txt")

    /** Las que se están descargando ahora, para no empezar dos veces la misma. */
    private val running = mutableSetOf<String>()

    /** La zona de [position], como se apunta. */
    fun zoneOf(position: Coordinates): String {
        val lat = (position.latitude / ZONE_DEGREES).roundToInt()
        val lon = (position.longitude / ZONE_DEGREES).roundToInt()
        return "${lat}_$lon"
    }

    /**
     * Si hay que descargar la zona de [position]: no se ha hecho nunca, o hace más
     * de una semana. Si toca, queda reservada hasta [done] o [failed].
     */
    @Synchronized
    fun claim(position: Coordinates, language: VoiceLanguage): Boolean {
        val key = key(position, language)
        if (key in running) return false
        val saved = read()[key]
        if (saved != null && now() - saved < FRESH_MS) return false
        running += key
        return true
    }

    /** Descargada: no se repite hasta dentro de una semana. */
    @Synchronized
    fun done(position: Coordinates, language: VoiceLanguage) {
        val key = key(position, language)
        running -= key
        val all = read() + (key to now())
        // Solo las más recientes: las demás ya se habrán borrado del mapa.
        val kept = all.entries.sortedByDescending { it.value }.take(MAX_ZONES)
        runCatching { file.writeText(kept.joinToString("\n") { "${it.key} ${it.value}" }) }
    }

    /** No se pudo: se intentará otra vez la próxima vez que se pase con red. */
    @Synchronized
    fun failed(position: Coordinates, language: VoiceLanguage) {
        running -= key(position, language)
    }

    /**
     * Los puntos que guardar para un trayecto que pasa por [path] (de donde está
     * el coche a la última parada): cada parada y, entre una y otra, uno cada
     * [stepMeters] en línea recta, uno por zona y como mucho [max], en el orden
     * del viaje. La línea recta no es la carretera, pero entre dos paradas de un
     * itinerario se separa poco de ella, y lo guardado se sirve hasta a unos 6 km.
     */
    fun along(path: List<Coordinates>, stepMeters: Double = STEP_M, max: Int = MAX_ALONG): List<Coordinates> {
        if (path.size < 2) return path.take(max)
        val points = buildList {
            path.zipWithNext { a, b ->
                val steps = ceil(a.distanceTo(b) / stepMeters).toInt().coerceAtLeast(1)
                for (i in 0 until steps) {
                    val t = i.toDouble() / steps
                    add(Coordinates(a.latitude + (b.latitude - a.latitude) * t, a.longitude + (b.longitude - a.longitude) * t))
                }
            }
            add(path.last())
        }
        return points.distinctBy(::zoneOf).take(max)
    }

    /** Cuántas zonas guardadas se conservan. El mapa guarda las mismas. */
    val capacity: Int get() = MAX_ZONES

    private fun key(position: Coordinates, language: VoiceLanguage) = "${zoneOf(position)}_${language.code}"

    private fun read(): Map<String, Long> = runCatching {
        if (!file.isFile) return emptyMap()
        file.readLines().mapNotNull { line ->
            val parts = line.trim().split(' ')
            if (parts.size != 2) return@mapNotNull null
            parts[1].toLongOrNull()?.let { parts[0] to it }
        }.toMap()
    }.getOrDefault(emptyMap())

    private companion object {
        /** ~5,5 km de lado: el radio de acción por defecto es de 3 km. */
        const val ZONE_DEGREES = 0.05
        const val FRESH_MS = 7L * 24 * 3600 * 1000
        const val MAX_ZONES = 20
        /** Algo menos que una zona: así no queda ninguna sin tocar entre dos puntos. */
        const val STEP_M = 4_000.0
        /** Las de un itinerario: caben en las guardadas y dejan sitio a las de alrededor. */
        const val MAX_ALONG = 14
    }
}
