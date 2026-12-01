package com.example.farmfeed.domain.usecase

import com.example.farmfeed.domain.model.FeedingEvent
import com.example.farmfeed.domain.model.FeedingOperationResult
import com.example.farmfeed.domain.model.Ingredient

/** Pure all-or-nothing stock calculation shared by the demo repository and unit tests. */
object PantryFeedingTransaction {
    data class Marked(val ingredients: List<Ingredient>, val result: FeedingOperationResult)
    sealed interface UndoResult {
        data class Restored(val ingredients: List<Ingredient>) : UndoResult
        data object AlreadyUndone : UndoResult
        data object MissingEvent : UndoResult
        data class MissingFeed(val feedName: String) : UndoResult
    }

    fun mark(
        ingredients: List<Ingredient>,
        event: FeedingEvent,
        activeEvents: List<FeedingEvent>,
        usedIdempotencyKeys: Set<String>
    ): Marked {
        if (event.quantities.isEmpty()) return Marked(ingredients, FeedingOperationResult.Failed("There are no feed quantities to deduct."))
        if (event.idempotencyKey in usedIdempotencyKeys || activeEvents.any {
                it.animalGroupId == event.animalGroupId && it.feedDate == event.feedDate && it.session == event.session
            }
        ) return Marked(ingredients, FeedingOperationResult.AlreadyRecorded)

        val byId = ingredients.associateBy { it.id }
        val requested = event.quantities.groupBy { it.ingredientId }.mapValues { (_, quantities) -> quantities.sumOf { it.quantityAmount } }
        for ((ingredientId, required) in requested) {
            val feed = byId[ingredientId] ?: event.quantities.first { it.ingredientId == ingredientId }.let {
                return Marked(ingredients, FeedingOperationResult.InsufficientStock(it.ingredientName, 0.0, required, it.unit))
            }
            if (!required.isFinite() || required <= 0.0 || feed.stockAmount + EPSILON < required) {
                val line = event.quantities.first { it.ingredientId == ingredientId }
                return Marked(ingredients, FeedingOperationResult.InsufficientStock(feed.name, feed.stockAmount, required, line.unit))
            }
        }

        val updated = ingredients.map { feed ->
            val required = requested[feed.id] ?: return@map feed
            feed.copy(stockAmount = (feed.stockAmount - required).coerceAtLeast(0.0))
        }
        return Marked(updated, FeedingOperationResult.Applied(event))
    }

    fun undo(ingredients: List<Ingredient>, event: FeedingEvent?, alreadyUndone: Boolean): UndoResult {
        if (alreadyUndone) return UndoResult.AlreadyUndone
        if (event == null) return UndoResult.MissingEvent
        val byId = ingredients.associateBy { it.id }
        val missing = event.quantities.firstOrNull { it.ingredientId !in byId }
        if (missing != null) return UndoResult.MissingFeed(missing.ingredientName)
        val restored = ingredients.map { feed ->
            val addition = event.quantities.filter { it.ingredientId == feed.id }.sumOf { it.quantityAmount }
            if (addition == 0.0) feed else feed.copy(stockAmount = feed.stockAmount + addition)
        }
        return UndoResult.Restored(restored)
    }

    private const val EPSILON = 0.000001
}
