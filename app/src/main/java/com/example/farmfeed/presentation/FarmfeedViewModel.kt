package com.example.farmfeed.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.farmfeed.data.repository.FarmfeedRepository
import com.example.farmfeed.domain.model.*
import com.example.farmfeed.domain.usecase.CalculateRation
import com.example.farmfeed.domain.usecase.GeneratePantryMix
import com.example.farmfeed.domain.usecase.CalculateFeedStockDays
import com.example.farmfeed.domain.usecase.SuggestRationAdjustment
import com.example.farmfeed.domain.usecase.SuggestionOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

data class FormulationInput(
    val animalId: String = "",
    val batchKg: String = "0",
    val quantities: Map<String, Double> = emptyMap(),
    val notUsedFeeds: List<String> = emptyList(),
    val programDays: String = "7",
    val feedingTime: String = "06:00",
    val mixPerCowKgPerDay: String = "",
    val feedingsPerDay: Int = 1
)

class FarmfeedViewModel(
    private val repository: FarmfeedRepository,
    private val userId: String
) : ViewModel() {
    val animals: StateFlow<List<AnimalGroup>> = repository.animals
    val ingredients: StateFlow<List<Ingredient>> = repository.ingredients
    val feedCatalog: StateFlow<List<Ingredient>> = repository.feedCatalog
    val targets: StateFlow<List<NutrientTarget>> = repository.targets
    val history: StateFlow<List<SavedFormulation>> = repository.history
    val milkProduction: StateFlow<List<MilkProductionRecord>> = repository.milkProduction
    val dailyFeedDeductions: StateFlow<List<DailyFeedDeduction>> = repository.dailyFeedDeductions
    val farmLocation: StateFlow<String> = repository.farmLocation
    val lowStockThresholdDays: StateFlow<Int> = repository.lowStockThresholdDays

    var input by mutableStateOf(FormulationInput())
        private set
    var busy by mutableStateOf(true)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var markingFed by mutableStateOf(false)
        private set
    private val undoingFeedingEvents = mutableSetOf<String>()
    private val calculator = CalculateRation()
    private val pantryMixer = GeneratePantryMix()

    init {
        viewModelScope.launch {
            try {
                repository.initialize()
                input = input.copy(animalId = animals.value.firstOrNull()?.id.orEmpty())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                message = failure.message ?: "Could not load farm data."
            } finally {
                busy = false
            }
        }
    }

    fun selectAnimal(id: String) {
        if (id != input.animalId) input = input.copy(animalId = id, batchKg = "0", quantities = emptyMap(), notUsedFeeds = emptyList(), mixPerCowKgPerDay = "", feedingsPerDay = 1)
    }

    fun setProgramDays(value: String) { input = input.copy(programDays = value.filter(Char::isDigit).take(3)) }
    fun setFeedingTime(value: String) { input = input.copy(feedingTime = value.take(5)) }
    fun setMixPerCowKgPerDay(value: String) { input = input.copy(mixPerCowKgPerDay = value.filter { it.isDigit() || it == '.' }.take(7)) }
    fun adjustMixPerCowKgPerDay(delta: Double) {
        val current = input.mixPerCowKgPerDay.toDoubleOrNull() ?: return
        input = input.copy(mixPerCowKgPerDay = "%.1f".format(Locale.US, (current + delta).coerceAtLeast(0.1)))
    }
    fun setFeedingsPerDay(value: Int) { if (value in 1..3) input = input.copy(feedingsPerDay = value) }

    fun generatePantryMix(selectedIngredientIds: Set<String>? = null): Boolean {
        val animal = animals.value.firstOrNull { it.id == input.animalId }
        if (animal == null) {
            message = "Select an animal group first."
            return false
        }
        val target = targets.value.firstOrNull { it.category == animal.category && it.stage == animal.stage }
        if (selectedIngredientIds != null && selectedIngredientIds.isEmpty()) {
            message = "Choose at least one feed from your pantry."
            return false
        }
        val generated = pantryMixer(animal, ingredients.value, target, selectedIngredientIds)
        if (generated == null) {
            message = "No suitable feed with stock and usable feed values is available for this group."
            return false
        }
        input = input.copy(
            batchKg = "%.3f".format(Locale.US, generated.batchKg).trimEnd('0').trimEnd('.'),
            quantities = generated.quantities,
            notUsedFeeds = generated.notUsed
        )
        message = if (target == null) {
            "Created an estimated ${"%.1f".format(generated.batchKg)} kg stock-based batch. Add a stage target to check nutrient fit."
        } else {
            "Created an estimated ${"%.1f".format(generated.batchKg)} kg batch using available stock and the saved stage target."
        }
        return true
    }

    fun addAnimal(value: AnimalGroup) {
        launchRepositoryAction { repository.addAnimal(value) }
    }

    fun deleteAnimal(id: String) {
        if (input.animalId == id) input = input.copy(animalId = "", batchKg = "0", quantities = emptyMap(), notUsedFeeds = emptyList())
        launchRepositoryAction { repository.deleteAnimal(id) }
    }

    fun updateFarmLocation(location: String) {
        launchRepositoryAction { repository.updateFarmLocation(location) }
    }

    fun updateLowStockThresholdDays(days: Int) {
        if (days !in 1..14) {
            message = "Choose a warning threshold from 1 to 14 days."
            return
        }
        launchRepositoryAction("Low-stock warning saved.") { repository.updateLowStockThresholdDays(days) }
    }

    fun feedStockForecasts() = CalculateFeedStockDays.calculate(
        ingredients = ingredients.value,
        plans = history.value,
        warnBelowDays = lowStockThresholdDays.value,
        animals = animals.value
    )

    fun refreshFarmData() {
        viewModelScope.launch {
            try {
                repository.refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                message = failure.message ?: "Could not refresh farm data."
            }
        }
    }

    fun addIngredient(value: Ingredient) { launchRepositoryAction { repository.addIngredient(value) } }
    fun addTarget(value: NutrientTarget) { launchRepositoryAction { repository.addTarget(value) } }
    fun updateIngredient(value: Ingredient) {
        launchRepositoryAction { repository.updateIngredient(value) }
    }

    fun deleteIngredient(id: String) {
        input = input.copy(quantities = input.quantities - id)
        launchRepositoryAction { repository.deleteIngredient(id) }
    }

    fun result(): RationResult? {
        val animal = animals.value.firstOrNull { it.id == input.animalId } ?: return null
        val target = targets.value.firstOrNull { it.category == animal.category && it.stage == animal.stage }
        return calculator(
            animal, input.batchKg.toDoubleOrNull() ?: 0.0,
            input.quantities, ingredients.value, target
        )
    }

    fun applyNutritionSuggestion() {
        val animal = animals.value.firstOrNull { it.id == input.animalId }
        val current = result()
        val target = animal?.let { group -> targets.value.firstOrNull { it.category == group.category && it.stage == group.stage } }
        if (current == null) {
            message = "Generate a recipe before applying a nutrition suggestion."
            return
        }
        when (val suggestion = SuggestRationAdjustment.suggest(current, ingredients.value, target)) {
            is SuggestionOutcome.Unavailable -> message = suggestion.message
            is SuggestionOutcome.Available -> {
                input = input.copy(
                    batchKg = "%.3f".format(Locale.US, suggestion.result.batchKg).trimEnd('0').trimEnd('.'),
                    quantities = suggestion.result.lines.associate { it.ingredientId to it.quantityAmount }
                )
                message = "Recipe adjusted toward the listed targets using pantry stock. Review the mix before saving."
            }
        }
    }

    fun markAsFed(onComplete: (FeedingOperationResult) -> Unit) {
        if (markingFed) return
        val animal = animals.value.firstOrNull { it.id == input.animalId }
        val mix = result()
        if (animal == null || mix == null || mix.lines.isEmpty()) {
            onComplete(FeedingOperationResult.Failed("Choose an animal group and generate a feed batch first."))
            return
        }
        val session = runCatching { LocalTime.parse(input.feedingTime).toString().take(5) }.getOrNull()
        if (session == null) {
            onComplete(FeedingOperationResult.Failed("Enter the feeding session as HH:mm."))
            return
        }
        val quantityLines = mix.lines.map { line ->
            val ingredient = ingredients.value.firstOrNull { it.id == line.ingredientId }
                ?: run {
                    onComplete(FeedingOperationResult.Failed("${line.ingredientName} is no longer in Pantry."))
                    return
                }
            FeedingQuantity(line.ingredientId, ingredient.name, line.quantityAmount, line.unit)
        }
        val eventKey = UUID.randomUUID().toString()
        val event = FeedingEvent(
            id = eventKey,
            idempotencyKey = eventKey,
            animalGroupId = animal.id,
            feedDate = LocalDate.now(java.time.ZoneId.of("Africa/Nairobi")).toString(),
            session = session,
            source = FeedingEventSource.MANUAL,
            quantities = quantityLines
        )
        markingFed = true
        viewModelScope.launch {
            val result = try {
                repository.markAsFed(event).also { operation ->
                    message = when (operation) {
                        is FeedingOperationResult.Applied -> "Marked fed. ${animal.name}’s batch was deducted from Pantry."
                        FeedingOperationResult.AlreadyRecorded -> "This group’s feeding session is already recorded. Pantry was not deducted again."
                        is FeedingOperationResult.InsufficientStock -> "Not enough ${operation.feedName}: ${"%.1f".format(operation.available)} ${operation.unit.shortLabel} available, ${"%.1f".format(operation.required)} ${operation.unit.shortLabel} required. Nothing was deducted."
                        is FeedingOperationResult.Failed -> operation.message
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                FeedingOperationResult.Failed(failure.message ?: "Could not mark the group as fed. Pantry was not changed.")
            } finally {
                markingFed = false
            }
            onComplete(result)
        }
    }

    fun undoFeedingEvent(eventId: String, onComplete: (Boolean) -> Unit) {
        if (!undoingFeedingEvents.add(eventId)) return
        viewModelScope.launch {
            val restored = try {
                repository.undoFeedingEvent(eventId).also { ok ->
                    message = if (ok) "Undo complete. Pantry stock was restored." else "This feeding event has already been undone or is no longer available."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                message = failure.message ?: "Could not undo this feeding event."
                false
            } finally {
                undoingFeedingEvents.remove(eventId)
            }
            onComplete(restored)
        }
    }

    fun saveResult() {
        val animal = animals.value.firstOrNull { it.id == input.animalId } ?: return
        val mix = result() ?: return
        val programDays = input.programDays.toIntOrNull()
        val scheduleTime = runCatching { LocalTime.parse(input.feedingTime) }.getOrNull()
        if (programDays == null || programDays !in 1..90 || scheduleTime == null) {
            message = "Choose a duration from 1 to 90 days and enter time as HH:mm (24-hour clock)."
            return
        }
        val mixPerCowKg = input.mixPerCowKgPerDay.toDoubleOrNull()
        if (mixPerCowKg == null || !mixPerCowKg.isFinite() || mixPerCowKg <= 0.0) {
            message = "Enter the as-fed mix amount in kg per cow per day before saving this plan. No default is available in the nutrition target data."
            return
        }
        if (input.feedingsPerDay !in 1..3) {
            message = "Choose 1, 2, or 3 feedings per day."
            return
        }
        if (mix.batchKg <= 0 || mix.lines.isEmpty() ||
            abs(mix.lines.sumOf { it.quantityKg } - mix.batchKg) > 0.05
        ) {
            message = "Enter a positive batch and make ingredient amounts add up to the batch."
            return
        }
        val shortage = mix.lines.firstOrNull { line ->
            val pantryItem = ingredients.value.firstOrNull { it.id == line.ingredientId }
            pantryItem == null || pantryItem.stockAmount + 0.0001 < line.quantityAmount
        }
        if (shortage != null) {
            val available = ingredients.value.firstOrNull { it.id == shortage.ingredientId }?.stockAmount ?: 0.0
            message = "Not enough ${shortage.ingredientName} in the pantry. Available: ${"%.1f".format(available)} ${shortage.unit.shortLabel}; needed: ${"%.1f".format(shortage.quantityAmount)} ${shortage.unit.shortLabel}. Update stock or reduce the mix."
            return
        }
        val item = SavedFormulation(
            UUID.randomUUID().toString(),
            animal.name + " · " + animal.stage,
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date()),
            mix,
            programDays = programDays,
            feedingTime = input.feedingTime,
            startDate = if (scheduleTime <= LocalTime.now()) LocalDate.now().plusDays(1).toString() else LocalDate.now().toString(),
            programStatus = "ACTIVE",
            mixPerCowKgPerDay = mixPerCowKg,
            feedingsPerDay = input.feedingsPerDay,
            headCountAtSave = animal.headCount
        )
        launchRepositoryAction(action = {
            repository.save(item)
            input = input.copy(batchKg = "0", quantities = emptyMap(), notUsedFeeds = emptyList())
        }, successMessage = "Daily feed program saved. Scheduled pantry deductions are enabled.")
    }

    fun deleteFormulation(id: String) {
        launchRepositoryAction { repository.deleteFormulation(id) }
    }

    fun resumeLowStockFeedProgram(id: String) {
        launchRepositoryAction("Feed program resumes tomorrow.") { repository.resumeLowStockFeedProgram(id) }
    }

    fun pauseFeedProgram(id: String) {
        launchRepositoryAction("Automatic pantry deductions paused.") { repository.pauseFeedProgram(id) }
    }

    fun updateFeedProgramSettings(id: String, mixPerAnimal: Double, feedingsPerDay: Int) {
        val plan = history.value.firstOrNull { it.id == id }
        val group = plan?.result?.animalGroupId?.let { groupId -> animals.value.firstOrNull { it.id == groupId } }
        if (plan == null || group == null || group.headCount <= 0) {
            message = "This plan has no current animal group. Restore or select the group before saving its daily amount."
            return
        }
        if (!mixPerAnimal.isFinite() || mixPerAnimal <= 0 || feedingsPerDay !in 1..3) {
            message = "Enter a positive kg-per-animal amount and choose 1, 2, or 3 feedings."
            return
        }
        launchRepositoryAction("Daily feeding sheet saved.") {
            repository.updateFeedProgramSettings(id, mixPerAnimal, feedingsPerDay, group.headCount)
        }
    }

    fun saveMilkProduction(animalGroupId: String, totalLitres: String, cowsMilked: String) {
        val group = animals.value.firstOrNull { it.id == animalGroupId }
        val litres = totalLitres.toDoubleOrNull()
        val headCount = cowsMilked.toIntOrNull()
        if (group == null || group.category != AnimalCategory.DAIRY_CATTLE || litres == null || litres < 0.0 || headCount == null || headCount !in 1..group.headCount) {
            message = "Enter today's milk total and a valid number of cows milked."
            return
        }
        val record = MilkProductionRecord(UUID.randomUUID().toString(), group.id, LocalDate.now().toString(), litres, headCount)
        launchRepositoryAction { repository.saveMilkProduction(record) }
    }

    fun deleteMilkProduction(id: String) {
        launchRepositoryAction("Milk record deleted.") { repository.deleteMilkProduction(id) }
    }

    private fun launchRepositoryAction(successMessage: String = "Saved to your Supabase farm.", action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                message = null
                action()
                message = successMessage
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                message = failure.message ?: "Could not save farm data."
            }
        }
    }
}
