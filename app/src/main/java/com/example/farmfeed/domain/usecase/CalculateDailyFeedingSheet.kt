package com.example.farmfeed.domain.usecase

import com.example.farmfeed.domain.model.FeedUnit
import com.example.farmfeed.domain.model.Ingredient
import com.example.farmfeed.domain.model.RationResult
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

data class DailyFeedingIngredient(
    val ingredientId: String,
    val name: String,
    val unit: FeedUnit,
    val groupAmountPerDay: Double,
    val amountPerAnimal: Double,
    val amountPerFeeding: Double,
    val groupKgPerDay: Double
)

data class DailyFeedingSheet(
    val animalCount: Int,
    val mixPerAnimalKgPerDay: Double,
    val totalGroupKgPerDay: Double,
    val feedingsPerDay: Int,
    val ingredients: List<DailyFeedingIngredient>
)

sealed interface DailyFeedingSheetResult {
    data class Ready(val sheet: DailyFeedingSheet) : DailyFeedingSheetResult
    data class Invalid(val message: String) : DailyFeedingSheetResult
}

/** Builds as-fed daily group quantities from the recipe proportions and an explicit per-animal amount. */
object CalculateDailyFeedingSheet {
    fun calculate(
        recipe: RationResult,
        pantry: List<Ingredient>,
        animalCount: Int,
        mixPerAnimalKgPerDay: Double?,
        feedingsPerDay: Int
    ): DailyFeedingSheetResult {
        if (animalCount <= 0) return DailyFeedingSheetResult.Invalid("This group has no animals. Update its animal count first.")
        if (mixPerAnimalKgPerDay == null || !mixPerAnimalKgPerDay.isFinite() || mixPerAnimalKgPerDay <= 0.0) {
            return DailyFeedingSheetResult.Invalid("Enter the as-fed mix amount in kg per animal per day before using this feeding sheet.")
        }
        if (feedingsPerDay !in 1..3) return DailyFeedingSheetResult.Invalid("Choose 1, 2, or 3 feedings per day.")
        if (recipe.batchKg <= 0.0 || !recipe.batchKg.isFinite() || recipe.lines.isEmpty()) {
            return DailyFeedingSheetResult.Invalid("This recipe has no usable batch amounts. Review or recreate the recipe.")
        }

        val pantryById = pantry.associateBy { it.id }
        val mergedLines = recipe.lines.groupBy { it.ingredientId }.mapNotNull { (id, lines) ->
            val ingredient = pantryById[id]
                ?: return DailyFeedingSheetResult.Invalid("${lines.first().ingredientName} is missing from Pantry. Update the plan before using it.")
            val kg = lines.sumOf { it.quantityKg }
            if (!kg.isFinite() || kg <= 0.0) return DailyFeedingSheetResult.Invalid("${ingredient.name} has an invalid recipe amount.")
            if (ingredient.unit == FeedUnit.LITRE && (ingredient.densityKgPerLitre ?: 0.0) <= 0.0) {
                return DailyFeedingSheetResult.Invalid("Add the density for liquid feed ${ingredient.name} before calculating litres.")
            }
            ingredient to kg
        }.sortedBy { it.first.id }

        val recipeKg = mergedLines.sumOf { it.second }
        if (recipeKg <= 0.0 || abs(recipeKg - recipe.batchKg) > BATCH_TOLERANCE_KG) {
            return DailyFeedingSheetResult.Invalid(
                "Recipe amounts total ${formatKg(recipeKg)} kg, but the saved batch is ${formatKg(recipe.batchKg)} kg. Review or recreate this plan before using it."
            )
        }

        val totalGroupKg = animalCount * mixPerAnimalKgPerDay
        if (!totalGroupKg.isFinite() || totalGroupKg <= 0.0) {
            return DailyFeedingSheetResult.Invalid("The daily group amount is outside the supported range.")
        }
        val totalMilliKg = (totalGroupKg * KG_PRECISION).roundToLong()
        val allocations = allocateMilliKg(totalMilliKg, mergedLines.map { it.second }, recipeKg)
        val sheetLines = mergedLines.mapIndexed { index, (ingredient, _) ->
            val massKg = allocations[index] / KG_PRECISION
            val amountInStockUnit = when (ingredient.unit) {
                FeedUnit.KG -> massKg
                FeedUnit.LITRE -> massKg / requireNotNull(ingredient.densityKgPerLitre)
            }
            DailyFeedingIngredient(
                ingredientId = ingredient.id,
                name = ingredient.name,
                unit = ingredient.unit,
                groupAmountPerDay = amountInStockUnit,
                amountPerAnimal = amountInStockUnit / animalCount,
                amountPerFeeding = amountInStockUnit / feedingsPerDay,
                groupKgPerDay = massKg
            )
        }.sortedWith(compareByDescending<DailyFeedingIngredient> { it.groupKgPerDay }.thenBy { it.name.lowercase() })

        return DailyFeedingSheetResult.Ready(
            DailyFeedingSheet(
                animalCount = animalCount,
                mixPerAnimalKgPerDay = mixPerAnimalKgPerDay,
                totalGroupKgPerDay = totalMilliKg / KG_PRECISION,
                feedingsPerDay = feedingsPerDay,
                ingredients = sheetLines
            )
        )
    }

    private fun allocateMilliKg(totalMilliKg: Long, lineMasses: List<Double>, recipeKg: Double): List<Double> {
        val exact = lineMasses.map { totalMilliKg * it / recipeKg }
        val base = exact.map { floor(it).toLong() }.toMutableList()
        var remainder = totalMilliKg - base.sum()
        val order = exact.indices.sortedByDescending { exact[it] - base[it] }
        var index = 0
        while (remainder > 0) {
            base[order[index % order.size]] += 1L
            index++
            remainder--
        }
        return base.map { it.toDouble() }
    }

    private fun formatKg(value: Double) = "%.3f".format(java.util.Locale.US, value).trimEnd('0').trimEnd('.')
    private const val KG_PRECISION = 1000.0
    private const val BATCH_TOLERANCE_KG = 0.05
}
