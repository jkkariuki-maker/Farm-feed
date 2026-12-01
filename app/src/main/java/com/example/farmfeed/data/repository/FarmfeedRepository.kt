package com.example.farmfeed.data.repository

import com.example.farmfeed.domain.model.*
import kotlinx.coroutines.flow.StateFlow

interface FarmfeedRepository {
    val animals: StateFlow<List<AnimalGroup>>
    val ingredients: StateFlow<List<Ingredient>>
    val feedCatalog: StateFlow<List<Ingredient>>
    val targets: StateFlow<List<NutrientTarget>>
    val history: StateFlow<List<SavedFormulation>>
    val milkProduction: StateFlow<List<MilkProductionRecord>>
    val dailyFeedDeductions: StateFlow<List<DailyFeedDeduction>>
    val farmLocation: StateFlow<String>
    val lowStockThresholdDays: StateFlow<Int>

    suspend fun initialize()
    suspend fun refresh()
    suspend fun updateFarmLocation(location: String)
    suspend fun updateLowStockThresholdDays(days: Int)
    suspend fun addAnimal(animal: AnimalGroup)
    suspend fun deleteAnimal(id: String)
    suspend fun addIngredient(ingredient: Ingredient)
    suspend fun addTarget(target: NutrientTarget)
    suspend fun updateIngredient(ingredient: Ingredient)
    suspend fun deleteIngredient(id: String)
    suspend fun save(item: SavedFormulation)
    suspend fun updateFeedProgramSettings(id: String, mixPerAnimalKgPerDay: Double, feedingsPerDay: Int, headCount: Int)
    suspend fun deleteFormulation(id: String)
    suspend fun resumeLowStockFeedProgram(id: String)
    suspend fun pauseFeedProgram(id: String)
    suspend fun saveMilkProduction(record: MilkProductionRecord)
    suspend fun deleteMilkProduction(id: String)
    suspend fun markAsFed(event: FeedingEvent): FeedingOperationResult
    suspend fun undoFeedingEvent(eventId: String): Boolean
}
