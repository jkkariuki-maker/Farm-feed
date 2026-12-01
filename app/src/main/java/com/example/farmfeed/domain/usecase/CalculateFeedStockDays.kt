package com.example.farmfeed.domain.usecase

import com.example.farmfeed.domain.model.AnimalGroup
import com.example.farmfeed.domain.model.Ingredient
import com.example.farmfeed.domain.model.SavedFormulation

/** A pantry stock forecast in the ingredient's own unit (kg or litres). */
data class FeedStockForecast(
    val ingredientId: String,
    val dailyUsage: Double,
    val daysRemaining: Double?,
    val isRunningLow: Boolean
)

/** Pure forecast calculation; it has no Android, database, or network dependencies. */
object CalculateFeedStockDays {
    fun calculate(
        ingredients: List<Ingredient>,
        plans: List<SavedFormulation>,
        warnBelowDays: Int,
        animals: List<AnimalGroup> = emptyList()
    ): List<FeedStockForecast> {
        require(warnBelowDays in 1..14) { "Low-stock threshold must be between 1 and 14 days." }

        val dailyUsageByFeed = mutableMapOf<String, Double>()
        plans.asSequence()
            .filter { it.programStatus == "ACTIVE" && it.remainingDays > 0 && it.programDays > 0 }
            .forEach { plan ->
                val groupCount = animals.firstOrNull { it.id == plan.result.animalGroupId }?.headCount
                    ?: plan.headCountAtSave
                    ?: 0
                val sheet = CalculateDailyFeedingSheet.calculate(
                    recipe = plan.result,
                    pantry = ingredients,
                    animalCount = groupCount,
                    mixPerAnimalKgPerDay = plan.mixPerCowKgPerDay,
                    feedingsPerDay = plan.feedingsPerDay
                ) as? DailyFeedingSheetResult.Ready ?: return@forEach
                sheet.sheet.ingredients.forEach { line ->
                    if (line.ingredientId.isNotBlank() && line.groupAmountPerDay > 0.0) {
                        dailyUsageByFeed[line.ingredientId] =
                            (dailyUsageByFeed[line.ingredientId] ?: 0.0) + line.groupAmountPerDay
                    }
                }
            }

        return ingredients.map { ingredient ->
            val dailyUsage = dailyUsageByFeed[ingredient.id] ?: 0.0
            val daysRemaining = if (dailyUsage > 0.0) ingredient.stockAmount.coerceAtLeast(0.0) / dailyUsage else null
            FeedStockForecast(
                ingredientId = ingredient.id,
                dailyUsage = dailyUsage,
                daysRemaining = daysRemaining,
                isRunningLow = daysRemaining != null && daysRemaining < warnBelowDays
            )
        }
    }
}
