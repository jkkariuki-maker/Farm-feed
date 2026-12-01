package com.example.farmfeed.domain.usecase

import com.example.farmfeed.domain.model.NutrientTarget
import kotlin.math.abs
import kotlin.math.max

enum class NutrientType(val label: String, val unit: String) {
    PROTEIN("Crude protein", "%"),
    ENERGY("Energy", "Mcal/kg"),
    FIBER("Fibre", "%"),
    CALCIUM("Calcium", "%")
}

enum class NutrientStatus(val label: String) {
    ON_TARGET("On target"),
    SLIGHTLY_LOW("Slightly low"),
    SLIGHTLY_HIGH("Slightly high"),
    OFF_TARGET("Off target"),
    MISSING_DATA("Missing target or data")
}

data class NutrientAssessment(
    val nutrient: NutrientType,
    val value: Double?,
    val minimum: Double?,
    val maximum: Double?,
    val status: NutrientStatus
)

data class NutritionReview(val assessments: List<NutrientAssessment>) {
    val targetsMet: Int get() = assessments.count { it.status == NutrientStatus.ON_TARGET }
    val targetsCount: Int get() = NutrientType.entries.size
    val hasMissing: Boolean get() = assessments.any { it.status == NutrientStatus.MISSING_DATA }
    val hasActionableOutOfRange: Boolean get() = assessments.any {
        it.status in setOf(NutrientStatus.SLIGHTLY_LOW, NutrientStatus.SLIGHTLY_HIGH, NutrientStatus.OFF_TARGET)
    }
}

/** Compares a blended recipe with the selected animal group's saved nutrient ranges. */
object CheckRationNutrition {
    fun evaluate(blended: BlendedNutrients, target: NutrientTarget?): NutritionReview {
        fun assessment(type: NutrientType, value: Double?, minimum: Double?, maximum: Double?): NutrientAssessment {
            val validRange = (minimum != null || maximum != null) &&
                (minimum == null || minimum.isFinite()) && (maximum == null || maximum.isFinite()) &&
                (minimum == null || maximum == null || maximum >= minimum)
            val status = when {
                value == null || !value.isFinite() || !validRange -> NutrientStatus.MISSING_DATA
                (minimum != null && value < minimum) -> {
                    if (minimum - value <= slightTolerance(type, minimum, maximum)) NutrientStatus.SLIGHTLY_LOW else NutrientStatus.OFF_TARGET
                }
                (maximum != null && value > maximum) -> {
                    if (value - maximum <= slightTolerance(type, minimum, maximum)) NutrientStatus.SLIGHTLY_HIGH else NutrientStatus.OFF_TARGET
                }
                else -> NutrientStatus.ON_TARGET
            }
            return NutrientAssessment(type, value, minimum, maximum, status)
        }

        return NutritionReview(
            listOf(
                assessment(NutrientType.PROTEIN, blended.proteinPct, target?.proteinMinPct, target?.proteinMaxPct),
                assessment(NutrientType.ENERGY, blended.energyMcalKg, target?.energyMinMcalKg, target?.energyMaxMcalKg),
                assessment(NutrientType.FIBER, blended.fiberPct, target?.fiberMinPct, target?.fiberMaxPct),
                assessment(NutrientType.CALCIUM, blended.calciumPct, target?.calciumMinPct, target?.calciumMaxPct)
            )
        )
    }

    private fun slightTolerance(type: NutrientType, minimum: Double?, maximum: Double?): Double {
        val targetScale = max(abs(minimum ?: 0.0), abs(maximum ?: 0.0))
        return if (type == NutrientType.ENERGY) max(0.1, targetScale * 0.05) else max(0.5, targetScale * 0.1)
    }
}
