package com.example.farmfeed.domain.model

enum class AnimalCategory(val label: String, val emoji: String) {
    DAIRY_CATTLE("Dairy cattle", "🐄"), BEEF_CATTLE("Beef cattle", "🐂"),
    POULTRY("Poultry", "🐔"), PIGS("Pigs", "🐖"), GOATS("Goats", "🐐"), SHEEP("Sheep", "🐑")
}

enum class FeedAudience(val label: String) {
    DAIRY_COWS("Dairy cows"), BEEF_COWS("Beef cows"), CALVES("Calves"), GENERAL("General for all")
}

data class FarmerProfile(val id: String, val name: String, val contact: String, val farmName: String, val location: String)
data class AnimalGroup(
    val id: String, val name: String, val category: AnimalCategory, val stage: String,
    val ageMonths: Int, val weightKg: Double, val headCount: Int,
    val breed: String = "", val growthGoalKgPerDay: Double? = null,
    val targetMilkLitresPerDay: Double? = null
)
data class NutrientTarget(
    val category: AnimalCategory,
    val stage: String,
    val proteinMinPct: Double,
    val energyMinMcalKg: Double,
    val fiberMinPct: Double,
    val fiberMaxPct: Double,
    val source: String,
    val proteinMaxPct: Double? = null,
    val energyMaxMcalKg: Double? = null,
    val calciumMinPct: Double? = null,
    val calciumMaxPct: Double? = null
)
enum class FeedUnit(val label: String, val shortLabel: String) {
    KG("Kilograms", "kg"), LITRE("Litres", "L")
}

data class Ingredient(
    val id: String, val name: String, val proteinPct: Double, val energyMcalKg: Double,
    val fiberPct: Double, val minerals: Map<String, Double>,
    val available: Boolean = true, val sourceNote: String = "",
    val audiences: Set<FeedAudience> = setOf(FeedAudience.GENERAL),
    val unit: FeedUnit = FeedUnit.KG,
    val densityKgPerLitre: Double? = null,
    val stockAmount: Double = 0.0
)

data class RationLine(
    val ingredientId: String, val ingredientName: String, val quantityKg: Double,
    val quantityAmount: Double = quantityKg, val unit: FeedUnit = FeedUnit.KG
)
enum class ResultStatus { ESTIMATE_MEETS_LISTED_TARGETS, INCOMPLETE, TARGETS_NOT_MET }
data class RationResult(val animalGroupId: String, val batchKg: Double, val lines: List<RationLine>, val proteinPct: Double, val energyMcalKg: Double, val fiberPct: Double, val status: ResultStatus)
data class SavedFormulation(
    val id: String,
    val animalName: String,
    val createdAt: String,
    val result: RationResult,
    val programDays: Int = 1,
    val remainingDays: Int = programDays,
    val feedingTime: String = "06:00",
    val startDate: String = createdAt.take(10),
    val programStatus: String = "PAUSED",
    val pauseReason: String = "",
    val mixPerCowKgPerDay: Double? = null,
    val feedingsPerDay: Int = 1,
    val headCountAtSave: Int? = null
)
data class MilkProductionRecord(
    val id: String, val animalGroupId: String, val recordDate: String,
    val totalLitres: Double, val cowsMilked: Int
)
data class DailyFeedDeduction(val formulationId: String, val feedDate: String)

enum class FeedingEventSource { MANUAL, SCHEDULED }
data class FeedingQuantity(
    val ingredientId: String,
    val ingredientName: String,
    val quantityAmount: Double,
    val unit: FeedUnit
)
data class FeedingEvent(
    val id: String,
    val idempotencyKey: String,
    val animalGroupId: String,
    val feedDate: String,
    val session: String,
    val source: FeedingEventSource,
    val quantities: List<FeedingQuantity>
)

sealed interface FeedingOperationResult {
    data class Applied(val event: FeedingEvent) : FeedingOperationResult
    data object AlreadyRecorded : FeedingOperationResult
    data class InsufficientStock(
        val feedName: String,
        val available: Double,
        val required: Double,
        val unit: FeedUnit
    ) : FeedingOperationResult
    data class Failed(val message: String) : FeedingOperationResult
}
