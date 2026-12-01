package com.example.farmfeed

import com.example.farmfeed.domain.model.FeedUnit
import com.example.farmfeed.domain.model.Ingredient
import com.example.farmfeed.domain.model.RationLine
import com.example.farmfeed.domain.model.RationResult
import com.example.farmfeed.domain.model.ResultStatus
import com.example.farmfeed.domain.usecase.CalculateDailyFeedingSheet
import com.example.farmfeed.domain.usecase.DailyFeedingSheetResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculateDailyFeedingSheetTest {
    private val recipe = RationResult(
        "group", 100.0,
        listOf(
            RationLine("forage", "Forage", 50.0),
            RationLine("meal", "Meal", 30.0),
            RationLine("molasses", "Molasses", 20.0, 10.0, FeedUnit.LITRE)
        ),
        12.0, 1.1, 25.0, ResultStatus.INCOMPLETE
    )
    private val pantry = listOf(
        ingredient("forage", "Forage"),
        ingredient("meal", "Meal"),
        ingredient("molasses", "Molasses", FeedUnit.LITRE, 2.0)
    )

    @Test fun tenAnimalsTimesNineteenPointFourSplitsByRecipeShare() {
        val sheet = ready(10, 19.4, 1)
        assertEquals(194.0, sheet.totalGroupKgPerDay, 0.0001)
        assertEquals(97.0, sheet.ingredients.first { it.ingredientId == "forage" }.groupKgPerDay, 0.001)
        assertEquals(58.2, sheet.ingredients.first { it.ingredientId == "meal" }.groupKgPerDay, 0.001)
        val molasses = sheet.ingredients.first { it.ingredientId == "molasses" }
        assertEquals(38.8, molasses.groupKgPerDay, 0.001)
        assertEquals(19.4, molasses.groupAmountPerDay, 0.001)
        assertEquals(194.0, sheet.ingredients.sumOf { it.groupKgPerDay }, 0.001)
    }

    @Test fun perFeedingAmountChangesForOneTwoOrThreeMeals() {
        assertEquals(194.0, ready(10, 19.4, 1).ingredients.first().amountPerFeeding, 0.001)
        assertEquals(97.0, ready(10, 19.4, 2).ingredients.first().amountPerFeeding, 0.001)
        assertEquals(194.0 / 3.0, ready(10, 19.4, 3).ingredients.first().amountPerFeeding, 0.001)
    }

    @Test fun liquidFeedIsReportedInLitres() {
        val molasses = ready(10, 19.4, 2).ingredients.first { it.ingredientId == "molasses" }
        assertEquals(FeedUnit.LITRE, molasses.unit)
        assertEquals(19.4, molasses.groupAmountPerDay, 0.001)
        assertEquals(9.7, molasses.amountPerFeeding, 0.001)
    }

    @Test fun zeroAnimalsReturnsClearError() {
        val result = CalculateDailyFeedingSheet.calculate(recipe, pantry, 0, 19.4, 2) as DailyFeedingSheetResult.Invalid
        assertTrue(result.message.contains("no animals", ignoreCase = true))
    }

    @Test fun missingPerAnimalAmountReturnsClearError() {
        val result = CalculateDailyFeedingSheet.calculate(recipe, pantry, 10, null, 2) as DailyFeedingSheetResult.Invalid
        assertTrue(result.message.contains("Enter", ignoreCase = true))
    }

    @Test fun roundingKeepsIngredientMassEqualToDailyTotal() {
        val lines = listOf(33.333, 33.333, 33.334).mapIndexed { i, kg -> RationLine("$i", "Feed $i", kg) }
        val mix = recipe.copy(batchKg = 100.0, lines = lines)
        val feeds = lines.mapIndexed { i, line -> ingredient("$i", line.ingredientName) }
        val sheet = (CalculateDailyFeedingSheet.calculate(mix, feeds, 7, 1.37, 3) as DailyFeedingSheetResult.Ready).sheet
        assertEquals(sheet.totalGroupKgPerDay, sheet.ingredients.sumOf { it.groupKgPerDay }, 0.000001)
        assertEquals(9.590, sheet.totalGroupKgPerDay, 0.000001)
    }

    private fun ready(heads: Int, perHead: Double, meals: Int) =
        (CalculateDailyFeedingSheet.calculate(recipe, pantry, heads, perHead, meals) as DailyFeedingSheetResult.Ready).sheet

    private fun ingredient(id: String, name: String, unit: FeedUnit = FeedUnit.KG, density: Double? = null) = Ingredient(
        id, name, 10.0, 1.0, 20.0, emptyMap(), unit = unit, densityKgPerLitre = density, stockAmount = 1000.0
    )
}
