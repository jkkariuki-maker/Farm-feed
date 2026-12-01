package com.example.farmfeed.domain.usecase

import com.example.farmfeed.domain.model.FeedUnit
import com.example.farmfeed.domain.model.Ingredient
import com.example.farmfeed.domain.model.NutrientTarget
import com.example.farmfeed.domain.model.RationLine
import com.example.farmfeed.domain.model.RationResult
import com.example.farmfeed.domain.model.ResultStatus
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

sealed interface SuggestionOutcome {
    data class Available(
        val result: RationResult,
        val scoreBefore: Double,
        val scoreAfter: Double
    ) : SuggestionOutcome

    data class Unavailable(val message: String) : SuggestionOutcome
}

/** Pure, stock-limited adjustment of the currently selected recipe; total batch mass is fixed. */
object SuggestRationAdjustment {
    private data class Axis(
        val minimum: Double?,
        val maximum: Double?,
        val value: (Ingredient) -> Double?
    )

    fun suggest(
        current: RationResult,
        ingredients: List<Ingredient>,
        target: NutrientTarget?
    ): SuggestionOutcome {
        if (target == null) return SuggestionOutcome.Unavailable("Set a nutrition target for this animal group first.")
        if (current.batchKg <= 0.0 || current.lines.isEmpty()) {
            return SuggestionOutcome.Unavailable("Generate a complete recipe before applying a suggestion.")
        }

        val ingredientById = ingredients.associateBy { it.id }
        val initialLines = current.lines.associateBy { it.ingredientId }
        val candidates = current.lines.mapNotNull { line ->
            val ingredient = ingredientById[line.ingredientId] ?: return@mapNotNull null
            if (!ingredient.available || ingredient.stockAmount <= 0.0) return@mapNotNull null
            val capacityKg = when (ingredient.unit) {
                FeedUnit.KG -> ingredient.stockAmount
                FeedUnit.LITRE -> ingredient.stockAmount * (ingredient.densityKgPerLitre ?: 0.0)
            }
            if (capacityKg <= 0.0 || !capacityKg.isFinite()) return@mapNotNull null
            ingredient to capacityKg
        }
        if (candidates.isEmpty()) return SuggestionOutcome.Unavailable("No selected feed has usable stock for a revised recipe.")

        val batchKg = current.batchKg
        if (candidates.sumOf { it.second } + EPSILON < batchKg) {
            return SuggestionOutcome.Unavailable("The selected feeds do not have enough total stock to make this batch.")
        }

        val axes = listOf(
            Axis(target.proteinMinPct, target.proteinMaxPct) { it.proteinPct.takeIf { value -> value in 0.0..100.0 } },
            Axis(target.energyMinMcalKg, target.energyMaxMcalKg) { it.energyMcalKg.takeIf { value -> value >= 0.0 } },
            Axis(target.fiberMinPct, target.fiberMaxPct) { it.fiberPct.takeIf { value -> value in 0.0..100.0 } },
            Axis(target.calciumMinPct, target.calciumMaxPct) { BlendRecipeNutrients.run { it.calciumPercentage() } }
        ).filter { axis ->
            (axis.minimum != null || axis.maximum != null) &&
                (axis.minimum == null || axis.maximum == null || axis.maximum >= axis.minimum) &&
                candidates.all { (ingredient, _) -> axis.value(ingredient) != null }
        }
        if (axes.isEmpty()) {
            return SuggestionOutcome.Unavailable("There is not enough complete feed-value and target data to calculate a safe suggestion.")
        }

        val amountsKg = candidates.map { (ingredient, capacity) ->
            min(initialLines[ingredient.id]?.quantityKg ?: 0.0, capacity).coerceAtLeast(0.0)
        }.toMutableList()
        if (!fillToBatch(amountsKg, candidates.map { it.second }, candidates.map { initialLines[it.first.id]?.quantityKg ?: 0.0 }, batchKg)) {
            return SuggestionOutcome.Unavailable("The available pantry stock cannot make this batch without exceeding a feed's stock.")
        }

        fun axisBlend(amounts: List<Double>, axis: Axis): Double = amounts.indices.sumOf { index ->
            amounts[index] * requireNotNull(axis.value(candidates[index].first))
        } / batchKg

        fun score(amounts: List<Double>): Double = axes.sumOf { axis ->
            val value = axisBlend(amounts, axis)
            val gap = when {
                axis.minimum != null && value < axis.minimum -> axis.minimum - value
                axis.maximum != null && value > axis.maximum -> value - axis.maximum
                else -> 0.0
            }
            val scale = max(when {
                axis.minimum != null && axis.maximum != null -> abs(axis.maximum - axis.minimum)
                else -> 0.0
            }, max(abs(axis.minimum ?: 0.0), abs(axis.maximum ?: 0.0)) * 0.1).coerceAtLeast(1.0)
            (gap / scale) * (gap / scale)
        }

        val before = score(amountsKg)
        if (before <= EPSILON) return SuggestionOutcome.Unavailable("The current recipe already meets the available targets.")

        val stepKg = max(batchKg / 200.0, 0.001)
        repeat(MAX_ITERATIONS) {
            var bestScore = score(amountsKg)
            var bestDonor = -1
            var bestReceiver = -1
            var bestTransfer = 0.0
            for (donor in amountsKg.indices) {
                if (amountsKg[donor] <= EPSILON) continue
                for (receiver in amountsKg.indices) {
                    if (receiver == donor) continue
                    val room = candidates[receiver].second - amountsKg[receiver]
                    if (room <= EPSILON) continue
                    val transfer = min(stepKg, min(amountsKg[donor], room))
                    val trial = amountsKg.toMutableList()
                    trial[donor] -= transfer
                    trial[receiver] += transfer
                    val trialScore = score(trial)
                    if (trialScore + SCORE_EPSILON < bestScore) {
                        bestScore = trialScore
                        bestDonor = donor
                        bestReceiver = receiver
                        bestTransfer = transfer
                    }
                }
            }
            if (bestDonor < 0) return@repeat
            amountsKg[bestDonor] -= bestTransfer
            amountsKg[bestReceiver] += bestTransfer
        }

        val after = score(amountsKg)
        if (after + SCORE_EPSILON >= before) {
            return SuggestionOutcome.Unavailable("No safer mix could be found with the selected feeds and current stock.")
        }

        val revisedLines = candidates.mapIndexedNotNull { index, (ingredient, _) ->
            val massKg = amountsKg[index]
            if (massKg <= EPSILON) return@mapIndexedNotNull null
            val amount = when (ingredient.unit) {
                FeedUnit.KG -> massKg
                FeedUnit.LITRE -> massKg / requireNotNull(ingredient.densityKgPerLitre)
            }
            RationLine(ingredient.id, ingredient.name, massKg, amount, ingredient.unit)
        }
        val revisedBlend = BlendRecipeNutrients.calculate(current.copy(lines = revisedLines), ingredients)
        val revisedReview = CheckRationNutrition.evaluate(revisedBlend, target)
        val requiredChecks = revisedReview.assessments.filter {
            it.nutrient in setOf(NutrientType.PROTEIN, NutrientType.ENERGY, NutrientType.FIBER)
        }
        val revisedResult = RationResult(
            animalGroupId = current.animalGroupId,
            batchKg = batchKg,
            lines = revisedLines,
            proteinPct = axisBlend(amountsKg, Axis(null, null) { it.proteinPct }),
            energyMcalKg = axisBlend(amountsKg, Axis(null, null) { it.energyMcalKg }),
            fiberPct = axisBlend(amountsKg, Axis(null, null) { it.fiberPct }),
            status = when {
                requiredChecks.any { it.status == NutrientStatus.MISSING_DATA } -> ResultStatus.INCOMPLETE
                requiredChecks.all { it.status == NutrientStatus.ON_TARGET } -> ResultStatus.ESTIMATE_MEETS_LISTED_TARGETS
                else -> ResultStatus.TARGETS_NOT_MET
            }
        )
        return SuggestionOutcome.Available(revisedResult, before, after)
    }

    private fun fillToBatch(amounts: MutableList<Double>, caps: List<Double>, original: List<Double>, batchKg: Double): Boolean {
        var remaining = batchKg - amounts.sum()
        repeat(amounts.size + 2) {
            if (remaining <= EPSILON) return true
            val eligible = amounts.indices.filter { caps[it] - amounts[it] > EPSILON }
            if (eligible.isEmpty()) return false
            val weightsTotal = eligible.sumOf { index -> if (original[index] > 0.0) original[index] else caps[index] }
            var filled = 0.0
            eligible.forEach { index ->
                val weight = if (original[index] > 0.0) original[index] else caps[index]
                val share = remaining * weight / weightsTotal
                val addition = min(share, caps[index] - amounts[index])
                amounts[index] += addition
                filled += addition
            }
            if (filled <= EPSILON) return false
            remaining = batchKg - amounts.sum()
        }
        return remaining <= EPSILON
    }

    private const val MAX_ITERATIONS = 2_000
    private const val EPSILON = 1e-8
    private const val SCORE_EPSILON = 1e-12
}
