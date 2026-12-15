package com.secretworld.auto.core.data

import com.secretworld.auto.domain.ItineraryDesigner
import com.secretworld.auto.domain.ItineraryProposal
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Dónde comer, pensado al armar el itinerario: cerca de la parada tras la que
 * toca o de otra a una hora parecida, donde menos rodeo dé. Lo usan el coche y el
 * teléfono.
 */
class MealFinder(private val search: OsmPlaceSearch) {

    /**
     * [proposal] con dónde comer. Si no hay en ninguna parte, se apunta que no
     * hay, para decirlo antes de salir. Sin red, o sin comida prevista, igual.
     */
    suspend fun complete(proposal: ItineraryProposal): ItineraryProposal {
        val planned = proposal.mealAfter ?: return proposal
        return withTimeoutOrNull(TIMEOUT_MS) {
            val found = ItineraryDesigner.mealSlots(proposal).take(SLOTS).associateWith { slot ->
                search.food(proposal.stops[slot].position, NEAR_M) ?: return@withTimeoutOrNull proposal
            }
            ItineraryDesigner.withBestMeal(proposal, found)?.let { return@withTimeoutOrNull it }
            // Cerca de ninguna: lo que haya a unos minutos en coche de la prevista, o nada.
            val wider = search.food(proposal.stops[planned].position, FAR_M) ?: return@withTimeoutOrNull proposal
            ItineraryDesigner.withMeal(proposal, planned, wider)
        } ?: proposal
    }

    private companion object {
        const val NEAR_M = 1_000.0
        const val FAR_M = 4_000.0
        /** En cuántas paradas se mira: cada una es una consulta. */
        const val SLOTS = 3
        const val TIMEOUT_MS = 6_000L
    }
}
