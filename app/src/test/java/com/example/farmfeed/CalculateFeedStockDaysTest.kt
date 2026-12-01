package com.example.farmfeed

import com.example.farmfeed.domain.model.FeedUnit
import com.example.farmfeed.domain.model.Ingredient
import com.example.farmfeed.domain.model.RationLine
import com.example.farmfeed.domain.model.RationResult
import com.example.farmfeed.domain.model.ResultStatus
import com.example.farmfeed.domain.model.SavedFormulation
import com.example.farmfeed.domain.usecase.CalculateFeedStockDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculateFeedStockDaysTest {
    @Test
    fun estimatesDaysFromCurrentStockAndActivePlanRate() {
        val result = CalculateFeedStockDays.calculate(
            ingredients = listOf(feed(stock = 30.0)),
            plans = listOf(plan(status = "ACTIVE", days = 10, lineAmount = 50.0, perAnimal = 5.0)),
            warnBelowDays = 3
        ).single()

        assertEquals(6.0, result.daysRemaining!!, 0.0001)
        assertEquals(5.0, result.dailyUsage, 0.0001)
        assertFalse(result.isRunningLow)
    }

    @Test
    fun addsDailyUsageAcrossActivePlansAndMarksFeedBelowThreshold() {
        val result = CalculateFeedStockDays.calculate(
            ingredients = listOf(feed(stock = 10.0)),
            plans = listOf(
                plan(status = "ACTIVE", days = 5, lineAmount = 20.0, perAnimal = 4.0),
                plan(id = "plan-2", status = "ACTIVE", days = 10, lineAmount = 20.0, perAnimal = 2.0)
            ),
            warnBelowDays = 3
        ).single()

        assertEquals(6.0, result.dailyUsage, 0.0001)
        assertEquals(10.0 / 6.0, result.daysRemaining!!, 0.0001)
        assertTrue(result.isRunningLow)
    }

    @Test
    fun ignoresPausedAndFinishedPlans() {
        val result = CalculateFeedStockDays.calculate(
            ingredients = listOf(feed(stock = 0.0)),
            plans = listOf(
                plan(status = "PAUSED", days = 5, lineAmount = 20.0, perAnimal = 4.0),
                plan(id = "plan-2", status = "ACTIVE", days = 0, lineAmount = 20.0, perAnimal = 2.0)
            ),
            warnBelowDays = 3
        ).single()

        assertEquals(0.0, result.dailyUsage, 0.0)
        assertNull(result.daysRemaining)
        assertFalse(result.isRunningLow)
    }

    @Test
    fun thresholdIsExclusiveAndSupportsLitresAsStockUnit() {
        val liquid = feed(stock = 6.0, unit = FeedUnit.LITRE)
        val result = CalculateFeedStockDays.calculate(
            ingredients = listOf(liquid),
            plans = listOf(plan(days = 3, lineAmount = 6.0, unit = FeedUnit.LITRE, perAnimal = 2.0)),
            warnBelowDays = 3
        ).single()

        assertEquals(3.0, result.daysRemaining!!, 0.0001)
        assertFalse(result.isRunningLow)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsThresholdOutsideSupportedRange() {
        CalculateFeedStockDays.calculate(emptyList(), emptyList(), warnBelowDays = 15)
    }

    private fun feed(stock: Double, unit: FeedUnit = FeedUnit.KG) = Ingredient(
        id = "feed-1", name = "Test feed", proteinPct = 10.0, energyMcalKg = 1.0,
        fiberPct = 20.0, minerals = emptyMap(), unit = unit, stockAmount = stock
    )

    private fun plan(
        id: String = "plan-1",
        status: String = "ACTIVE",
        days: Int,
        lineAmount: Double,
        perAnimal: Double,
        unit: FeedUnit = FeedUnit.KG
    ): SavedFormulation {
        val line = RationLine("feed-1", "Test feed", lineAmount, lineAmount, unit)
        return SavedFormulation(
            id = id,
            animalName = "Dairy group",
            createdAt = "2026-11-20",
            result = RationResult("group-1", lineAmount, listOf(line), 10.0, 1.0, 20.0, ResultStatus.INCOMPLETE),
            programDays = days,
            remainingDays = days,
            programStatus = status,
            mixPerCowKgPerDay = perAnimal,
            headCountAtSave = 1
        )
    }
}
