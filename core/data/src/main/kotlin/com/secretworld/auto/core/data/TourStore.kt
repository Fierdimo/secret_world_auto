package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.ItineraryRequest
import com.secretworld.auto.domain.MealPlan
import com.secretworld.auto.domain.Pace
import com.secretworld.auto.domain.Place
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * El itinerario en marcha, por dónde va. En Android Auto la app se cierra al
 * desconectar el cable —una parada a repostar, a comer— y el recorrido no puede
 * acabarse con ella: se apunta a cada paso y al volver se retoma.
 *
 * Uno solo, y caduca: pasadas [FRESH_MS] sin tocarlo, es de otro viaje.
 */
class TourStore(root: File, private val now: () -> Long = System::currentTimeMillis) {

    private val file = File(root, "tour.json")

    /** Por dónde va el recorrido. Las horas, en milisegundos del reloj. */
    data class Progress(
        val proposal: ItineraryProposal,
        val index: Int,
        /** Tras qué parada queda por comer; `null` si ya se comió o no tocaba. */
        val mealAfter: Int?,
        val startedAt: Long,
        val visited: Set<String> = emptySet(),
        val heard: Set<String> = emptySet(),
        /** Cuándo se llegó a la parada de ahora, si ya se llegó. */
        val arrivedAt: Long? = null,
        /** Se ha preguntado si parar a comer, y no se ha contestado. */
        val lunchOffered: Boolean = false,
        val eating: Place? = null,
        /** El guardado que se recorre: los cambios van encima de él. */
        val savedId: String? = null,
    )

    @Synchronized
    fun save(progress: Progress) {
        runCatching {
            // Aparte y de una vez: si se corta la corriente a medias, queda lo de antes.
            val draft = File(file.path + ".new")
            draft.writeText(json.encodeToString(Stored.serializer(), Stored.of(progress, now())))
            draft.renameTo(file)
        }
    }

    /** El que quedó a medias, o `null` si no lo hay, es viejo o no se entiende. */
    @Synchronized
    fun load(): Progress? {
        if (!file.isFile) return null
        val stored = runCatching { json.decodeFromString(Stored.serializer(), file.readText()) }.getOrNull()
        val progress = stored?.takeIf { now() - it.savedAt in 0..FRESH_MS }?.toProgress()
        if (progress == null) clear()
        return progress
    }

    @Synchronized
    fun clear() {
        file.delete()
    }

    @Serializable
    private data class Stored(
        val savedAt: Long,
        val stops: List<StoredPlace>,
        val minutes: Int,
        val plannedMeal: Int?,
        val pace: String?,
        val fromLat: Double?,
        val fromLon: Double?,
        val startMinute: Int,
        val arrivals: List<Int>,
        val stays: List<Int>,
        val meal: List<StoredPlace>?,
        val index: Int,
        val mealAfter: Int?,
        val startedAt: Long,
        val visited: Set<String>,
        val heard: Set<String>,
        val arrivedAt: Long?,
        val lunchOffered: Boolean,
        val eating: StoredPlace?,
        val savedId: String?,
    ) {
        fun toProgress(): Progress? {
            if (index !in stops.indices) return null
            return Progress(
                proposal = ItineraryProposal(
                    stops = stops.map(StoredPlace::toPlace),
                    minutes = minutes,
                    mealAfter = plannedMeal,
                    request = ItineraryRequest(pace = Pace.entries.firstOrNull { it.name == pace }),
                    from = if (fromLat != null && fromLon != null) Coordinates(fromLat, fromLon) else null,
                    startMinute = startMinute,
                    arrivals = arrivals,
                    stays = stays,
                    meal = meal?.let { MealPlan(it.map(StoredPlace::toPlace)) },
                ),
                index = index,
                mealAfter = mealAfter,
                startedAt = startedAt,
                visited = visited,
                heard = heard,
                arrivedAt = arrivedAt,
                lunchOffered = lunchOffered,
                eating = eating?.toPlace(),
                savedId = savedId,
            )
        }

        companion object {
            fun of(progress: Progress, savedAt: Long) = with(progress.proposal) {
                Stored(
                    savedAt = savedAt,
                    stops = stops.map(StoredPlace::of),
                    minutes = minutes,
                    plannedMeal = mealAfter,
                    pace = request.pace?.name,
                    fromLat = from?.latitude,
                    fromLon = from?.longitude,
                    startMinute = startMinute,
                    arrivals = arrivals,
                    stays = stays,
                    meal = meal?.options?.map(StoredPlace::of),
                    index = progress.index,
                    mealAfter = progress.mealAfter,
                    startedAt = progress.startedAt,
                    visited = progress.visited,
                    heard = progress.heard,
                    arrivedAt = progress.arrivedAt,
                    lunchOffered = progress.lunchOffered,
                    eating = progress.eating?.let(StoredPlace::of),
                    savedId = progress.savedId,
                )
            }
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        /** Una comida larga o una tarde en la playa, sí; de un día para otro, no. */
        const val FRESH_MS = 12L * 3600 * 1000
    }
}
