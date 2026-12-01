package com.example.farmfeed.domain.usecase

import com.example.farmfeed.domain.model.*
import kotlin.math.max
import kotlin.math.min

data class GeneratedPantryMix(
    val batchKg: Double,
    val quantities: Map<String, Double>,
    val notUsed: List<String>
)

/** Builds an estimated batch from feeds that are in stock and allowed for the selected group. */
class GeneratePantryMix {
    operator fun invoke(
        animal: AnimalGroup,
        pantry: List<Ingredient>,
        target: NutrientTarget?,
        selectedIngredientIds: Set<String>? = null
    ): GeneratedPantryMix? {
        val audience = when {
            animal.stage.contains("calf", ignoreCase = true) -> FeedAudience.CALVES
            animal.category == AnimalCategory.DAIRY_CATTLE -> FeedAudience.DAIRY_COWS
            animal.category == AnimalCategory.BEEF_CATTLE -> FeedAudience.BEEF_COWS
            else -> FeedAudience.GENERAL
        }
        val inGroup = pantry.filter {
            it.available && it.stockAmount > 0 &&
                (FeedAudience.GENERAL in it.audiences || audience in it.audiences) &&
                (selectedIngredientIds == null || it.id in selectedIngredientIds)
        }
        val usable = inGroup.filter { ingredient ->
            val hasNutrientProfile = ingredient.proteinPct > 0 || ingredient.energyMcalKg > 0 || ingredient.fiberPct > 0
            val hasUsableUnit = ingredient.unit == FeedUnit.KG || (ingredient.densityKgPerLitre ?: 0.0) > 0
            hasNutrientProfile && hasUsableUnit
        }
        if (usable.isEmpty()) return null

        fun stockKg(ingredient: Ingredient): Double = when (ingredient.unit) {
            FeedUnit.KG -> ingredient.stockAmount
            FeedUnit.LITRE -> ingredient.stockAmount * (ingredient.densityKgPerLitre ?: 0.0)
        }

        val stocksKg = usable.map(::stockKg)
        val totalAvailableKg = stocksKg.sum()
        if (totalAvailableKg <= 0) return null

        // Generate a practical batch up to 100 kg, or use all usable stock if less is available.
        val batchKg = min(MAX_BATCH_KG, totalAvailableKg)
        val amountsKg = stocksKg.map { it * batchKg / totalAvailableKg }.toMutableList()
        if (target != null) improveMatch(amountsKg, stocksKg, usable, target, batchKg)

        val quantities = usable.mapIndexedNotNull { index, ingredient ->
            val amountKg = amountsKg[index]
            if (amountKg <= 0.0001) null else ingredient.id to when (ingredient.unit) {
                FeedUnit.KG -> amountKg
                FeedUnit.LITRE -> amountKg / requireNotNull(ingredient.densityKgPerLitre)
            }
        }.toMap()

        return GeneratedPantryMix(
            batchKg = amountsKg.sum(),
            quantities = quantities,
            notUsed = inGroup.filterNot { it in usable }.map { it.name }
        )
    }

    private fun improveMatch(
        amountsKg: MutableList<Double>,
        stockKg: List<Double>,
        ingredients: List<Ingredient>,
        target: NutrientTarget,
        batchKg: Double
    ) {
        if (batchKg <= 0 || amountsKg.size < 2) return
        val stepKg = max(0.05, batchKg / 100.0)

        fun score(amounts: List<Double>): Double {
            val total = amounts.sum()
            if (total <= 0) return Double.POSITIVE_INFINITY
            val protein = amounts.indices.sumOf { amounts[it] * ingredients[it].proteinPct } / total
            val energy = amounts.indices.sumOf { amounts[it] * ingredients[it].energyMcalKg } / total
            val fiber = amounts.indices.sumOf { amounts[it] * ingredients[it].fiberPct } / total
            val proteinGap = max(0.0, target.proteinMinPct - protein) / max(1.0, target.proteinMinPct)
            val energyGap = max(0.0, target.energyMinMcalKg - energy) / max(0.1, target.energyMinMcalKg)
            val fiberGap = when {
                fiber < target.fiberMinPct -> (target.fiberMinPct - fiber) / max(1.0, target.fiberMaxPct - target.fiberMinPct)
                fiber > target.fiberMaxPct -> (fiber - target.fiberMaxPct) / max(1.0, target.fiberMaxPct - target.fiberMinPct)
                else -> 0.0
            }
            return proteinGap * proteinGap + energyGap * energyGap + fiberGap * fiberGap
        }

        repeat(MAX_ADJUSTMENTS) {
            val currentScore = score(amountsKg)
            var bestScore = currentScore
            var bestDonor = -1
            var bestReceiver = -1
            var bestTransfer = 0.0

            for (donor in amountsKg.indices) {
                if (amountsKg[donor] <= stepKg) continue
                for (receiver in amountsKg.indices) {
                    if (receiver == donor) continue
                    val capacity = stockKg[receiver] - amountsKg[receiver]
                    if (capacity <= 0) continue
                    val transfer = min(stepKg, min(amountsKg[donor], capacity))
                    val candidate = amountsKg.toMutableList()
                    candidate[donor] -= transfer
                    candidate[receiver] += transfer
                    val candidateScore = score(candidate)
                    if (candidateScore + SCORE_EPSILON < bestScore) {
                        bestScore = candidateScore
                        bestDonor = donor
                        bestReceiver = receiver
                        bestTransfer = transfer
                    }
                }
            }

            if (bestDonor < 0) return
            amountsKg[bestDonor] -= bestTransfer
            amountsKg[bestReceiver] += bestTransfer
        }
    }

    private companion object {
        const val MAX_BATCH_KG = 100.0
        const val MAX_ADJUSTMENTS = 500
        const val SCORE_EPSILON = 0.0000001
    }
}
