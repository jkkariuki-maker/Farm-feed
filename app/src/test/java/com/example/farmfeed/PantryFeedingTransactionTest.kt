package com.example.farmfeed

import com.example.farmfeed.domain.model.FeedingEvent
import com.example.farmfeed.domain.model.FeedingEventSource
import com.example.farmfeed.domain.model.FeedingOperationResult
import com.example.farmfeed.domain.model.FeedingQuantity
import com.example.farmfeed.domain.model.FeedUnit
import com.example.farmfeed.domain.model.Ingredient
import com.example.farmfeed.domain.usecase.PantryFeedingTransaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PantryFeedingTransactionTest {
    @Test
    fun successfulDeductionUpdatesAllFeeds() {
        val stock = listOf(feed("hay", 20.0), feed("meal", 12.0))

        val result = PantryFeedingTransaction.mark(stock, event(), emptyList(), emptySet())

        assertTrue(result.result is FeedingOperationResult.Applied)
        assertEquals(15.0, result.ingredients.first { it.id == "hay" }.stockAmount, 0.0)
        assertEquals(10.0, result.ingredients.first { it.id == "meal" }.stockAmount, 0.0)
    }

    @Test
    fun insufficientStockLeavesEveryFeedUnchanged() {
        val stock = listOf(feed("hay", 20.0), feed("meal", 1.0))

        val result = PantryFeedingTransaction.mark(stock, event(), emptyList(), emptySet())

        assertTrue(result.result is FeedingOperationResult.InsufficientStock)
        assertEquals(stock, result.ingredients)
        assertEquals("meal", (result.result as FeedingOperationResult.InsufficientStock).feedName)
    }

    @Test
    fun manualFeedingDoesNotDeductAfterScheduledEventForSameGroupDateAndSession() {
        val stock = listOf(feed("hay", 20.0), feed("meal", 12.0))
        val scheduled = event(source = FeedingEventSource.SCHEDULED, id = "scheduled-key")

        val result = PantryFeedingTransaction.mark(stock, event(), listOf(scheduled), setOf(scheduled.idempotencyKey))

        assertEquals(FeedingOperationResult.AlreadyRecorded, result.result)
        assertEquals(stock, result.ingredients)
    }

    @Test
    fun undoRestoresTheExactAmounts() {
        val stock = listOf(feed("hay", 20.0), feed("meal", 12.0))
        val feeding = event()
        val marked = PantryFeedingTransaction.mark(stock, feeding, emptyList(), emptySet())
        val deducted = marked.ingredients

        val undo = PantryFeedingTransaction.undo(deducted, feeding, alreadyUndone = false)

        assertTrue(undo is PantryFeedingTransaction.UndoResult.Restored)
        assertEquals(stock, (undo as PantryFeedingTransaction.UndoResult.Restored).ingredients)
    }

    @Test
    fun undoCannotRestoreTheSameEventTwice() {
        val feeding = event()
        val deducted = PantryFeedingTransaction.mark(listOf(feed("hay", 20.0), feed("meal", 12.0)), feeding, emptyList(), emptySet()).ingredients
        val restored = PantryFeedingTransaction.undo(deducted, feeding, alreadyUndone = false) as PantryFeedingTransaction.UndoResult.Restored

        val secondUndo = PantryFeedingTransaction.undo(restored.ingredients, feeding, alreadyUndone = true)

        assertEquals(PantryFeedingTransaction.UndoResult.AlreadyUndone, secondUndo)
        assertEquals(20.0, restored.ingredients.first { it.id == "hay" }.stockAmount, 0.0)
    }

    private fun event(source: FeedingEventSource = FeedingEventSource.MANUAL, id: String = "manual-key") = FeedingEvent(
        id = id,
        idempotencyKey = id,
        animalGroupId = "group-1",
        feedDate = "2026-11-20",
        session = "06:00",
        source = source,
        quantities = listOf(
            FeedingQuantity("hay", "Rhodes grass hay", 5.0, FeedUnit.KG),
            FeedingQuantity("meal", "Dairy meal", 2.0, FeedUnit.KG)
        )
    )

    private fun feed(id: String, stock: Double) = Ingredient(
        id = id, name = id, proteinPct = 12.0, energyMcalKg = 2.0,
        fiberPct = 20.0, minerals = emptyMap(), unit = FeedUnit.KG, stockAmount = stock
    )
}
