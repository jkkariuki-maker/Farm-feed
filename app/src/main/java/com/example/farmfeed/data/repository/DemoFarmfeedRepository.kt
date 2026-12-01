package com.example.farmfeed.data.repository

import com.example.farmfeed.domain.model.*
import com.example.farmfeed.domain.usecase.PantryFeedingTransaction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class DemoFarmfeedRepository : FarmfeedRepository {
    private val _animals = MutableStateFlow<List<AnimalGroup>>(emptyList())
    override val animals = _animals.asStateFlow()
    private val _ingredients = MutableStateFlow<List<Ingredient>>(emptyList())
    override val ingredients = _ingredients.asStateFlow()
    private val _feedCatalog = MutableStateFlow(StandardFeedCatalog.entries)
    override val feedCatalog = _feedCatalog.asStateFlow()
    private val _targets = MutableStateFlow<List<NutrientTarget>>(emptyList())
    override val targets = _targets.asStateFlow()
    private val _history = MutableStateFlow<List<SavedFormulation>>(emptyList())
    override val history = _history.asStateFlow()
    private val _milkProduction = MutableStateFlow<List<MilkProductionRecord>>(emptyList())
    override val milkProduction = _milkProduction.asStateFlow()
    private val _dailyFeedDeductions = MutableStateFlow<List<DailyFeedDeduction>>(emptyList())
    override val dailyFeedDeductions = _dailyFeedDeductions.asStateFlow()
    private val _farmLocation = MutableStateFlow("")
    override val farmLocation = _farmLocation.asStateFlow()
    private val _lowStockThresholdDays = MutableStateFlow(3)
    override val lowStockThresholdDays = _lowStockThresholdDays.asStateFlow()
    private val feedingEvents = mutableListOf<FeedingEvent>()
    private val usedFeedingEventKeys = mutableSetOf<String>()
    private val undoneFeedingEventIds = mutableSetOf<String>()

    override suspend fun initialize() = Unit
    override suspend fun refresh() = Unit
    override suspend fun updateFarmLocation(location: String) { _farmLocation.value = location }
    override suspend fun updateLowStockThresholdDays(days: Int) {
        require(days in 1..14)
        _lowStockThresholdDays.value = days
    }
    override suspend fun addIngredient(ingredient: Ingredient) { _ingredients.value = _ingredients.value + ingredient }
    override suspend fun addTarget(target: NutrientTarget) { _targets.value = _targets.value.filterNot { it.category == target.category && it.stage == target.stage } + target }
    override suspend fun addAnimal(animal: AnimalGroup) { _animals.value = _animals.value + animal }
    override suspend fun deleteAnimal(id: String) {
        _animals.value = _animals.value.filterNot { it.id == id }
        _milkProduction.value = _milkProduction.value.filterNot { it.animalGroupId == id }
        _history.value = _history.value.map { saved ->
            if (saved.result.animalGroupId == id) saved.copy(result = saved.result.copy(animalGroupId = "")) else saved
        }
    }
    override suspend fun updateIngredient(ingredient: Ingredient) { _ingredients.value = _ingredients.value.map { if (it.id == ingredient.id) ingredient else it } }
    override suspend fun deleteIngredient(id: String) { _ingredients.value = _ingredients.value.filterNot { it.id == id } }
    override suspend fun save(item: SavedFormulation) { _history.value = _history.value + item }
    override suspend fun updateFeedProgramSettings(id: String, mixPerAnimalKgPerDay: Double, feedingsPerDay: Int, headCount: Int) {
        require(mixPerAnimalKgPerDay > 0.0 && mixPerAnimalKgPerDay.isFinite() && feedingsPerDay in 1..3 && headCount > 0)
        _history.value = _history.value.map { saved ->
            if (saved.id == id) saved.copy(
                mixPerCowKgPerDay = mixPerAnimalKgPerDay,
                feedingsPerDay = feedingsPerDay,
                headCountAtSave = headCount,
                programStatus = if (saved.programStatus == "PAUSED_NEEDS_DAILY_AMOUNT") "PAUSED" else saved.programStatus,
                pauseReason = if (saved.pauseReason.contains("per-animal", ignoreCase = true)) "" else saved.pauseReason
            ) else saved
        }
    }
    override suspend fun deleteFormulation(id: String) { _history.value = _history.value.filterNot { it.id == id } }
    override suspend fun resumeLowStockFeedProgram(id: String) {
        _history.value = _history.value.map { saved ->
            if (saved.id == id && saved.programStatus in setOf("PAUSED_LOW_STOCK", "PAUSED")) saved.copy(programStatus = "ACTIVE", startDate = java.time.LocalDate.now().plusDays(1).toString(), pauseReason = "") else saved
        }
    }
    override suspend fun pauseFeedProgram(id: String) {
        _history.value = _history.value.map { saved ->
            if (saved.id == id && saved.programStatus == "ACTIVE") saved.copy(programStatus = "PAUSED", pauseReason = "Paused by farmer.") else saved
        }
    }
    override suspend fun saveMilkProduction(record: MilkProductionRecord) {
        _milkProduction.value = _milkProduction.value.filterNot { it.animalGroupId == record.animalGroupId && it.recordDate == record.recordDate } + record
    }
    override suspend fun deleteMilkProduction(id: String) { _milkProduction.value = _milkProduction.value.filterNot { it.id == id } }

    override suspend fun markAsFed(event: FeedingEvent): FeedingOperationResult {
        val mutation = PantryFeedingTransaction.mark(
            ingredients = _ingredients.value,
            event = event,
            activeEvents = feedingEvents,
            usedIdempotencyKeys = usedFeedingEventKeys
        )
        if (mutation.result is FeedingOperationResult.Applied) {
            _ingredients.value = mutation.ingredients
            feedingEvents += event
            usedFeedingEventKeys += event.idempotencyKey
        }
        return mutation.result
    }

    override suspend fun undoFeedingEvent(eventId: String): Boolean {
        val event = feedingEvents.firstOrNull { it.id == eventId }
        when (val result = PantryFeedingTransaction.undo(
            ingredients = _ingredients.value,
            event = event,
            alreadyUndone = eventId in undoneFeedingEventIds
        )) {
            is PantryFeedingTransaction.UndoResult.Restored -> {
                _ingredients.value = result.ingredients
                feedingEvents.removeAll { it.id == eventId }
                undoneFeedingEventIds += eventId
                return true
            }
            else -> return false
        }
    }
}
