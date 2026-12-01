package com.example.farmfeed.domain.usecase

import com.example.farmfeed.domain.model.*
import kotlin.math.abs

/** Calculates estimated nutrients for a user-entered mix. */
class CalculateRation {
    operator fun invoke(animal: AnimalGroup, batchKg: Double, quantities: Map<String, Double>, ingredients: List<Ingredient>, target: NutrientTarget?): RationResult {
        val chosen = ingredients.filter { it.available && it.id in quantities }
        fun amount(i: Ingredient) = (quantities[i.id] ?: 0.0).coerceAtLeast(0.0)
        fun massKg(i: Ingredient) = when (i.unit) {
            FeedUnit.KG -> amount(i)
            FeedUnit.LITRE -> amount(i) * (i.densityKgPerLitre ?: 0.0)
        }
        val total = chosen.sumOf(::massKg)
        fun avg(read: (Ingredient) -> Double) = if (total > 0) chosen.sumOf { read(it) * massKg(it) } / total else 0.0
        val lines = chosen.mapNotNull { ingredient ->
            val supplied = amount(ingredient)
            if (supplied <= 0) null else RationLine(
                ingredient.id, ingredient.name, massKg(ingredient), supplied, ingredient.unit
            )
        }
        val protein = avg { it.proteinPct }
        val energy = avg { it.energyMcalKg }
        val fiber = avg { it.fiberPct }
        val missingLiquidDensity = chosen.any { it.unit == FeedUnit.LITRE && it.densityKgPerLitre == null && amount(it) > 0 }
        val complete = target != null && !missingLiquidDensity && batchKg > 0 && abs(batchKg - total) <= 0.05 && lines.isNotEmpty()
        val status = when {
            !complete -> ResultStatus.INCOMPLETE
            protein < target!!.proteinMinPct || energy < target.energyMinMcalKg || fiber !in target.fiberMinPct..target.fiberMaxPct -> ResultStatus.TARGETS_NOT_MET
            else -> ResultStatus.ESTIMATE_MEETS_LISTED_TARGETS
        }
        return RationResult(animal.id, batchKg, lines, protein, energy, fiber, status)
    }
}
