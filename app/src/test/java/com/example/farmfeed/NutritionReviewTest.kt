package com.example.farmfeed

import com.example.farmfeed.domain.model.AnimalCategory
import com.example.farmfeed.domain.model.FeedUnit
import com.example.farmfeed.domain.model.Ingredient
import com.example.farmfeed.domain.model.NutrientTarget
import com.example.farmfeed.domain.model.RationLine
import com.example.farmfeed.domain.model.RationResult
import com.example.farmfeed.domain.model.ResultStatus
import com.example.farmfeed.domain.usecase.BlendRecipeNutrients
import com.example.farmfeed.domain.usecase.CheckRationNutrition
import com.example.farmfeed.domain.usecase.NutrientStatus
import com.example.farmfeed.domain.usecase.NutrientType
import com.example.farmfeed.domain.usecase.SuggestRationAdjustment
import com.example.farmfeed.domain.usecase.SuggestionOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NutritionReviewTest {
    @Test
    fun blendInsideRangesReportsAllFourTargetsOnTarget() {
        val ingredients = listOf(
            feed("a", protein = 18.0, energy = 2.0, fibre = 20.0, calcium = 0.6),
            feed("b", protein = 22.0, energy = 2.4, fibre = 16.0, calcium = 0.8)
        )
        val result = ration("a" to 5.0, "b" to 5.0)

        val blend = BlendRecipeNutrients.calculate(result, ingredients)
        val review = CheckRationNutrition.evaluate(blend, target())

        assertEquals(20.0, blend.proteinPct!!, 0.0001)
        assertEquals(2.2, blend.energyMcalKg!!, 0.0001)
        assertEquals(18.0, blend.fiberPct!!, 0.0001)
        assertEquals(0.7, blend.calciumPct!!, 0.0001)
        assertEquals(4, review.targetsMet)
        assertTrue(review.assessments.all { it.status == NutrientStatus.ON_TARGET })
    }

    @Test
    fun lowProteinIsReportedAsOutsideTarget() {
        val ingredients = listOf(feed("a", protein = 8.0, energy = 2.1, fibre = 18.0, calcium = 0.7))
        val review = CheckRationNutrition.evaluate(
            BlendRecipeNutrients.calculate(ration("a" to 10.0), ingredients), target(proteinMin = 16.0)
        )

        assertEquals(NutrientStatus.OFF_TARGET, review.assessments.first { it.nutrient == NutrientType.PROTEIN }.status)
        assertEquals(3, review.targetsMet)
    }

    @Test
    fun suggestionMovesRecipeTowardProteinTargetAndKeepsBatchMass() {
        val ingredients = listOf(
            feed("low", protein = 5.0, energy = 2.0, fibre = 20.0, calcium = 0.6, stock = 10.0),
            feed("high", protein = 40.0, energy = 2.0, fibre = 20.0, calcium = 0.6, stock = 10.0)
        )
        val current = ration("low" to 9.9, "high" to 0.1)

        val outcome = SuggestRationAdjustment.suggest(current, ingredients, target(proteinMin = 20.0))

        assertTrue(outcome is SuggestionOutcome.Available)
        val revised = (outcome as SuggestionOutcome.Available).result
        assertEquals(10.0, revised.lines.sumOf { it.quantityKg }, 0.0001)
        assertTrue(revised.proteinPct >= 19.9)
        assertTrue(outcome.scoreAfter < outcome.scoreBefore)
    }

    @Test
    fun suggestionNeverExceedsPantryStock() {
        val ingredients = listOf(
            feed("low", protein = 5.0, energy = 2.0, fibre = 20.0, calcium = 0.6, stock = 9.5),
            feed("high", protein = 40.0, energy = 2.0, fibre = 20.0, calcium = 0.6, stock = 2.0)
        )
        val current = ration("low" to 9.0, "high" to 1.0)

        val outcome = SuggestRationAdjustment.suggest(current, ingredients, target(proteinMin = 20.0))

        assertTrue(outcome is SuggestionOutcome.Available)
        val revised = (outcome as SuggestionOutcome.Available).result
        assertEquals(current.batchKg, revised.batchKg, 0.0001)
        revised.lines.forEach { line ->
            val item = ingredients.first { it.id == line.ingredientId }
            val amountInPantryUnits = if (item.unit == FeedUnit.KG) line.quantityKg else line.quantityAmount
            assertTrue("${item.name} exceeds pantry stock", amountInPantryUnits <= item.stockAmount + 0.0001)
        }
    }

    @Test
    fun missingCalciumOrTargetIsShownAsMissingInsteadOfThrowing() {
        val ingredientWithoutCalcium = feed("a", protein = 18.0, energy = 2.0, fibre = 20.0, calcium = null)
        val blend = BlendRecipeNutrients.calculate(ration("a" to 10.0), listOf(ingredientWithoutCalcium))
        val review = CheckRationNutrition.evaluate(blend, target(calciumMin = 0.5))
        val noTargetReview = CheckRationNutrition.evaluate(blend, null)

        assertEquals(NutrientStatus.MISSING_DATA, review.assessments.first { it.nutrient == NutrientType.CALCIUM }.status)
        assertEquals(0, noTargetReview.targetsMet)
        assertTrue(noTargetReview.assessments.all { it.status == NutrientStatus.MISSING_DATA })
        assertEquals(ResultStatus.INCOMPLETE, ration("a" to 10.0).status)
    }

    private fun ration(vararg amounts: Pair<String, Double>) = RationResult(
        animalGroupId = "group",
        batchKg = amounts.sumOf { it.second },
        lines = amounts.map { (id, kg) -> RationLine(id, id, kg) },
        proteinPct = 0.0,
        energyMcalKg = 0.0,
        fiberPct = 0.0,
        status = ResultStatus.INCOMPLETE
    )

    private fun target(
        proteinMin: Double = 18.0,
        calciumMin: Double? = 0.5
    ) = NutrientTarget(
        category = AnimalCategory.DAIRY_CATTLE,
        stage = "Lactating",
        proteinMinPct = proteinMin,
        energyMinMcalKg = 2.0,
        fiberMinPct = 10.0,
        fiberMaxPct = 30.0,
        source = "test",
        proteinMaxPct = 24.0,
        energyMaxMcalKg = 2.8,
        calciumMinPct = calciumMin,
        calciumMaxPct = calciumMin?.plus(0.5)
    )

    private fun feed(
        id: String,
        protein: Double,
        energy: Double,
        fibre: Double,
        calcium: Double?,
        stock: Double = 100.0
    ) = Ingredient(
        id = id,
        name = id,
        proteinPct = protein,
        energyMcalKg = energy,
        fiberPct = fibre,
        minerals = calcium?.let { mapOf("calcium_pct" to it) } ?: emptyMap(),
        unit = FeedUnit.KG,
        stockAmount = stock
    )
}
