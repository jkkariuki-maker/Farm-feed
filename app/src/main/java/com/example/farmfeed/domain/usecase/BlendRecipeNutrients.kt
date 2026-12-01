package com.example.farmfeed.domain.usecase

import com.example.farmfeed.domain.model.Ingredient
import com.example.farmfeed.domain.model.RationResult

data class BlendedNutrients(
    val proteinPct: Double?,
    val energyMcalKg: Double?,
    val fiberPct: Double?,
    val calciumPct: Double?
)

/** Pure weighted nutrient blend over recipe mass in kg. */
object BlendRecipeNutrients {
    fun calculate(result: RationResult, ingredients: List<Ingredient>): BlendedNutrients {
        val lines = result.lines.filter { it.quantityKg > 0.0 && it.quantityKg.isFinite() }
        val totalKg = lines.sumOf { it.quantityKg }
        if (totalKg <= 0.0) return BlendedNutrients(null, null, null, null)

        val ingredientById = ingredients.associateBy { it.id }
        fun blend(value: (Ingredient) -> Double?): Double? {
            var weightedTotal = 0.0
            for (line in lines) {
                val ingredient = ingredientById[line.ingredientId] ?: return null
                val nutrientValue = value(ingredient)?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
                weightedTotal += nutrientValue * line.quantityKg
            }
            return weightedTotal / totalKg
        }

        return BlendedNutrients(
            proteinPct = blend { it.proteinPct.takeIf { value -> value <= 100.0 } },
            energyMcalKg = blend { it.energyMcalKg },
            fiberPct = blend { it.fiberPct.takeIf { value -> value <= 100.0 } },
            calciumPct = blend { it.calciumPercentage() }
        )
    }

    fun Ingredient.calciumPercentage(): Double? = minerals.entries
        .firstOrNull { it.key.equals("calcium_pct", ignoreCase = true) || it.key.equals("calcium", ignoreCase = true) }
        ?.value
        ?.takeIf { it.isFinite() && it in 0.0..100.0 }
}
