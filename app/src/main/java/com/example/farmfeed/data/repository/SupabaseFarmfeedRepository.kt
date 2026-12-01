package com.example.farmfeed.data.repository

import com.example.farmfeed.domain.model.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

class SupabaseFarmfeedRepository(
    private val client: SupabaseClient,
    private val userId: String
) : FarmfeedRepository {
    private val _animals = MutableStateFlow<List<AnimalGroup>>(emptyList())
    override val animals = _animals.asStateFlow()
    private val _ingredients = MutableStateFlow<List<Ingredient>>(emptyList())
    override val ingredients = _ingredients.asStateFlow()
    private val _feedCatalog = MutableStateFlow<List<Ingredient>>(emptyList())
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
    private val manualFeedingEvents = mutableMapOf<String, FeedingEvent>()
    private var farmId: String? = null

    override suspend fun initialize() {
        val farms = client.from("farms").select(columns = Columns.list("id, location, low_stock_threshold_days")).decodeList<FarmRow>()
        farmId = farms.firstOrNull()?.id
        _farmLocation.value = farms.firstOrNull()?.location.orEmpty()
        _lowStockThresholdDays.value = farms.firstOrNull()?.lowStockThresholdDays?.coerceIn(1, 14) ?: 3
        if (farmId == null) {
            client.from("farms").insert(NewFarm(ownerId = userId, name = "My Farm"))
            val createdFarm = client.from("farms").select(columns = Columns.list("id, location, low_stock_threshold_days")).decodeList<FarmRow>().firstOrNull()
            farmId = createdFarm?.id
                ?: error("Farm creation succeeded but no farm was returned.")
        }
        refresh()
    }

    override suspend fun saveMilkProduction(record: MilkProductionRecord) {
        val currentFarmId = requireNotNull(farmId)
        client.from("milk_production_records").upsert(MilkProductionWrite(
            id = record.id, farmId = currentFarmId, animalGroupId = record.animalGroupId,
            recordDate = record.recordDate, totalLitres = record.totalLitres, cowsMilked = record.cowsMilked
        )) { onConflict = "farm_id,livestock_group_id,record_date" }
        refresh()
    }

    override suspend fun deleteMilkProduction(id: String) {
        val currentFarmId = requireNotNull(farmId)
        client.from("milk_production_records").delete {
            filter { eq("id", id); eq("farm_id", currentFarmId) }
        }
        refresh()
    }

    override suspend fun markAsFed(event: FeedingEvent): FeedingOperationResult {
        val currentFarmId = requireNotNull(farmId)
        val result = client.postgrest.rpc("mark_feeding_event", MarkFeedingEventRpc(
            idempotencyKey = event.idempotencyKey,
            farmId = currentFarmId,
            livestockGroupId = event.animalGroupId,
            feedDate = event.feedDate,
            session = event.session,
            quantities = event.quantities.map { QuantityWrite(it.ingredientId, it.ingredientName, it.quantityAmount, it.unit.name) }
        )).decodeAs<FeedingEventRpcResult>()
        val operation = when (result.status) {
            "APPLIED" -> FeedingOperationResult.Applied(event)
            "ALREADY_RECORDED" -> FeedingOperationResult.AlreadyRecorded
            "INSUFFICIENT_STOCK" -> FeedingOperationResult.InsufficientStock(
                result.feedName.orEmpty(), result.available ?: 0.0, result.required ?: 0.0,
                result.unit?.let { FeedUnit.valueOf(it) } ?: FeedUnit.KG
            )
            else -> FeedingOperationResult.Failed(result.message ?: "The feeding event could not be recorded.")
        }
        if (operation is FeedingOperationResult.Applied) {
            manualFeedingEvents[event.idempotencyKey] = event
            applyLocalFeedingQuantities(event, multiplier = -1.0)
        }
        refreshAfterFeeding()
        return operation
    }

    override suspend fun undoFeedingEvent(eventId: String): Boolean {
        val currentFarmId = requireNotNull(farmId)
        val result = client.postgrest.rpc("undo_feeding_event", UndoFeedingEventRpc(eventId, currentFarmId))
            .decodeAs<UndoFeedingEventRpcResult>()
        if (result.restored) {
            manualFeedingEvents.remove(eventId)?.let { event -> applyLocalFeedingQuantities(event, multiplier = 1.0) }
        }
        refreshAfterFeeding()
        return result.restored
    }

    private suspend fun refreshAfterFeeding() {
        try {
            refresh()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // The RPC has already committed; local pantry state was updated above when applicable.
        }
    }

    private fun applyLocalFeedingQuantities(event: FeedingEvent, multiplier: Double) {
        val amounts = event.quantities.groupBy { it.ingredientId }.mapValues { (_, lines) -> lines.sumOf { it.quantityAmount } }
        _ingredients.value = _ingredients.value.map { ingredient ->
            val change = amounts[ingredient.id] ?: return@map ingredient
            ingredient.copy(stockAmount = (ingredient.stockAmount + multiplier * change).coerceAtLeast(0.0))
        }
    }

    override suspend fun updateFarmLocation(location: String) {
        val id = requireNotNull(farmId)
        client.from("farms").update(FarmLocationWrite(location.trim())) { filter { eq("id", id) } }
        _farmLocation.value = location.trim()
    }

    override suspend fun updateLowStockThresholdDays(days: Int) {
        require(days in 1..14) { "Low-stock warning threshold must be between 1 and 14 days." }
        val id = requireNotNull(farmId)
        client.from("farms").update(LowStockThresholdWrite(days)) { filter { eq("id", id) } }
        _lowStockThresholdDays.value = days
    }

    override suspend fun refresh() {
        val currentFarmId = requireNotNull(farmId) { "Farm data has not been initialized." }
        _animals.value = client.from("livestock_groups").select(columns = Columns.list("id, farm_id, name, category, production_stage, age_months, average_weight_kg, head_count, breed, growth_goal_kg_per_day, target_milk_litres_per_day")).decodeList<AnimalRow>()
            .filter { it.farmId == currentFarmId }.map { it.toDomain() }
        _ingredients.value = client.from("ingredients").select(columns = Columns.list("id, farm_id, name, protein_pct, energy_mcal_kg, fiber_pct, minerals, feed_audiences, unit_of_measure, density_kg_per_litre, stock_amount, available, source_note")).decodeList<IngredientRow>()
            .filter { it.farmId == currentFarmId }.map { it.toDomain() }
        _feedCatalog.value = client.from("feed_catalog").select(columns = Columns.list("id, name, protein_pct, energy_mcal_kg, fiber_pct, feed_audiences, unit_of_measure, density_kg_per_litre, source_note"))
            .decodeList<FeedCatalogRow>().map { it.toDomain() }
        _targets.value = client.from("nutrient_targets").select(columns = Columns.list("farm_id, category, production_stage, protein_min_pct, protein_max_pct, energy_min_mcal_kg, energy_max_mcal_kg, fiber_min_pct, fiber_max_pct, calcium_min_pct, calcium_max_pct, source")).decodeList<TargetRow>()
            .filter { it.farmId == currentFarmId }.map { it.toDomain() }
        _milkProduction.value = client.from("milk_production_records")
            .select(columns = Columns.list("id, farm_id, livestock_group_id, record_date, total_litres, cows_milked"))
            .decodeList<MilkProductionRow>().filter { it.farmId == currentFarmId }.map { it.toDomain() }
        _dailyFeedDeductions.value = client.from("daily_feed_deductions")
            .select(columns = Columns.list("farm_id, formulation_id, feed_date"))
            .decodeList<DailyFeedDeductionRow>().filter { it.farmId == currentFarmId }
            .map { DailyFeedDeduction(it.formulationId, it.feedDate) }
        val formulationRows = client.from("formulations").select(columns = Columns.list("id, farm_id, livestock_group_id, name, batch_kg, protein_pct, energy_mcal_kg, fiber_pct, result_status, created_at, program_days, remaining_days, feeding_time, start_date, program_status, pause_reason, mix_per_cow_kg, feedings_per_day, head_count_at_save")).decodeList<FormulationRow>()
            .filter { it.farmId == currentFarmId }
        _history.value = formulationRows.map { row ->
            val lines = client.from("formulation_lines").select(columns = Columns.list("ingredient_id, ingredient_name, quantity_kg, quantity_amount, quantity_unit")) {
                filter { eq("formulation_id", row.id) }
            }.decodeList<FormulationLineRow>().map { it.toDomain() }
            SavedFormulation(
                id = row.id,
                animalName = row.name,
                createdAt = row.createdAt.take(10),
                result = RationResult(
                    animalGroupId = row.livestockGroupId.orEmpty(),
                    batchKg = row.batchKg,
                    lines = lines,
                    proteinPct = row.proteinPct,
                    energyMcalKg = row.energyMcalKg,
                    fiberPct = row.fiberPct,
                    status = ResultStatus.valueOf(row.resultStatus)
                ),
                programDays = row.programDays,
                remainingDays = row.remainingDays,
                feedingTime = row.feedingTime.take(5),
                startDate = row.startDate.ifBlank { row.createdAt.take(10) },
                programStatus = row.programStatus,
                pauseReason = row.pauseReason,
                mixPerCowKgPerDay = row.mixPerCowKg,
                feedingsPerDay = row.feedingsPerDay,
                headCountAtSave = row.headCountAtSave
            )
        }
    }

    override suspend fun addAnimal(animal: AnimalGroup) {
        val currentFarmId = requireNotNull(farmId)
        client.from("livestock_groups").insert(AnimalWrite(
            id = animal.id, farmId = currentFarmId, name = animal.name,
            category = animal.category.name, productionStage = animal.stage,
            ageMonths = animal.ageMonths, averageWeightKg = animal.weightKg,
            headCount = animal.headCount, breed = animal.breed,
            growthGoalKgPerDay = animal.growthGoalKgPerDay,
            targetMilkLitresPerDay = animal.targetMilkLitresPerDay
        ))
        refresh()
    }

    override suspend fun deleteAnimal(id: String) {
        val currentFarmId = requireNotNull(farmId)
        client.postgrest.rpc("delete_livestock_group", DeleteLivestockGroupRpc(id, currentFarmId))
        refresh()
    }

    override suspend fun addTarget(target: NutrientTarget) {
        val currentFarmId = requireNotNull(farmId)
        client.from("nutrient_targets").upsert(
            TargetWrite(
                farmId = currentFarmId,
                category = target.category.name,
                productionStage = target.stage,
                proteinMinPct = target.proteinMinPct,
                proteinMaxPct = target.proteinMaxPct,
                energyMinMcalKg = target.energyMinMcalKg,
                energyMaxMcalKg = target.energyMaxMcalKg,
                fiberMinPct = target.fiberMinPct,
                fiberMaxPct = target.fiberMaxPct,
                calciumMinPct = target.calciumMinPct,
                calciumMaxPct = target.calciumMaxPct,
                source = target.source
            )
        ) {
            onConflict = "farm_id,category,production_stage"
        }
        refresh()
    }
    override suspend fun addIngredient(ingredient: Ingredient) {
        val currentFarmId = requireNotNull(farmId)
        client.from("ingredients").insert(IngredientWrite(
            id = ingredient.id, farmId = currentFarmId, name = ingredient.name,
            proteinPct = ingredient.proteinPct, energyMcalKg = ingredient.energyMcalKg,
            fiberPct = ingredient.fiberPct, minerals = ingredient.minerals,
            feedAudiences = ingredient.audiences.map { it.name },
            available = ingredient.available, sourceNote = ingredient.sourceNote,
            unitOfMeasure = ingredient.unit.name, densityKgPerLitre = ingredient.densityKgPerLitre,
            stockAmount = ingredient.stockAmount
        ))
        refresh()
    }
    override suspend fun updateIngredient(ingredient: Ingredient) {
        val currentFarmId = requireNotNull(farmId)
        client.from("ingredients").upsert(IngredientWrite(
            id = ingredient.id, farmId = currentFarmId, name = ingredient.name,
            proteinPct = ingredient.proteinPct, energyMcalKg = ingredient.energyMcalKg,
            fiberPct = ingredient.fiberPct, minerals = ingredient.minerals,
            feedAudiences = ingredient.audiences.map { it.name },
            available = ingredient.available, sourceNote = ingredient.sourceNote,
            unitOfMeasure = ingredient.unit.name, densityKgPerLitre = ingredient.densityKgPerLitre,
            stockAmount = ingredient.stockAmount
        ))
        refresh()
    }

    override suspend fun deleteIngredient(id: String) {
        val currentFarmId = requireNotNull(farmId)
        client.from("ingredients").delete {
            filter {
                eq("id", id)
                eq("farm_id", currentFarmId)
            }
        }
        refresh()
    }

    override suspend fun save(item: SavedFormulation) {
        val currentFarmId = requireNotNull(farmId)
        val result = item.result
        client.postgrest.rpc("save_daily_feed_program", SaveFeedProgramRpc(
            id = item.id,
            farmId = currentFarmId,
            livestockGroupId = result.animalGroupId.takeIf { it.isNotBlank() },
            name = item.animalName,
            batchKg = result.batchKg,
            proteinPct = result.proteinPct,
            energyMcalKg = result.energyMcalKg,
            fiberPct = result.fiberPct,
            resultStatus = result.status.name,
            programDays = item.programDays,
            mixPerCowKg = requireNotNull(item.mixPerCowKgPerDay),
            feedingsPerDay = item.feedingsPerDay,
            headCountAtSave = requireNotNull(item.headCountAtSave),
            feedingTime = item.feedingTime,
            startDate = item.startDate,
            lines = result.lines.map { line ->
                SaveFeedPlanLineRpc(line.ingredientId, line.ingredientName, line.quantityKg, line.quantityAmount, line.unit.name)
            }
        ))
        refresh()
    }

    override suspend fun updateFeedProgramSettings(id: String, mixPerAnimalKgPerDay: Double, feedingsPerDay: Int, headCount: Int) {
        val currentFarmId = requireNotNull(farmId)
        client.postgrest.rpc("update_daily_feed_program_settings", UpdateDailyFeedProgramSettingsRpc(
            formulationId = id,
            farmId = currentFarmId,
            mixPerCowKg = mixPerAnimalKgPerDay,
            feedingsPerDay = feedingsPerDay,
            headCountAtSave = headCount
        ))
        refresh()
    }

    override suspend fun deleteFormulation(id: String) {
        client.from("formulations").delete { filter { eq("id", id) } }
        refresh()
    }

    override suspend fun resumeLowStockFeedProgram(id: String) {
        val currentFarmId = requireNotNull(farmId)
        client.postgrest.rpc("resume_low_stock_feed_program", ResumeFeedProgramRpc(id, currentFarmId))
        refresh()
    }

    override suspend fun pauseFeedProgram(id: String) {
        val currentFarmId = requireNotNull(farmId)
        client.postgrest.rpc("pause_daily_feed_program", ResumeFeedProgramRpc(id, currentFarmId))
        refresh()
    }

    private fun AnimalRow.toDomain() = AnimalGroup(
        id, name, AnimalCategory.valueOf(category), productionStage,
        ageMonths, averageWeightKg, headCount, breed,
        growthGoalKgPerDay, targetMilkLitresPerDay
    )

    private fun IngredientRow.toDomain() = Ingredient(
        id, name, proteinPct, energyMcalKg, fiberPct, minerals, available, sourceNote,
        feedAudiences.mapNotNull { value -> FeedAudience.entries.firstOrNull { it.name == value } }.toSet().ifEmpty { setOf(FeedAudience.GENERAL) },
        FeedUnit.valueOf(unitOfMeasure), densityKgPerLitre, stockAmount
    )

    private fun FeedCatalogRow.toDomain() = Ingredient(
        id, name, proteinPct, energyMcalKg, fiberPct, emptyMap(), true, sourceNote,
        feedAudiences.mapNotNull { value -> FeedAudience.entries.firstOrNull { it.name == value } }.toSet().ifEmpty { setOf(FeedAudience.GENERAL) },
        FeedUnit.valueOf(unitOfMeasure), densityKgPerLitre
    )

    private fun MilkProductionRow.toDomain() = MilkProductionRecord(id, livestockGroupId, recordDate, totalLitres, cowsMilked)

    private fun TargetRow.toDomain() = NutrientTarget(
        AnimalCategory.valueOf(category), productionStage, proteinMinPct,
        energyMinMcalKg, fiberMinPct, fiberMaxPct, source,
        proteinMaxPct, energyMaxMcalKg, calciumMinPct, calciumMaxPct
    )

    private fun FormulationLineRow.toDomain() = RationLine(
        ingredientId.orEmpty(), ingredientName, quantityKg,
        quantityAmount, FeedUnit.valueOf(quantityUnit)
    )
}

@Serializable
private data class FarmRow(
    val id: String,
    val location: String = "",
    @SerialName("low_stock_threshold_days") val lowStockThresholdDays: Int = 3
)

@Serializable
private data class FarmLocationWrite(val location: String)

@Serializable
private data class LowStockThresholdWrite(@SerialName("low_stock_threshold_days") val days: Int)

@Serializable
private data class NewFarm(
    @SerialName("owner_id") val ownerId: String,
    val name: String,
    val location: String = "",
)

@Serializable
private data class AnimalRow(
    val id: String,
    @SerialName("farm_id") val farmId: String,
    val name: String,
    val category: String,
    @SerialName("production_stage") val productionStage: String,
    @SerialName("age_months") val ageMonths: Int,
    @SerialName("average_weight_kg") val averageWeightKg: Double,
    @SerialName("head_count") val headCount: Int,
    val breed: String = "",
    @SerialName("growth_goal_kg_per_day") val growthGoalKgPerDay: Double? = null,
    @SerialName("target_milk_litres_per_day") val targetMilkLitresPerDay: Double? = null
)

@Serializable
private data class AnimalWrite(
    val id: String,
    @SerialName("farm_id") val farmId: String,
    val name: String,
    val category: String,
    @SerialName("production_stage") val productionStage: String,
    @SerialName("age_months") val ageMonths: Int,
    @SerialName("average_weight_kg") val averageWeightKg: Double,
    @SerialName("head_count") val headCount: Int,
    val breed: String,
    @SerialName("growth_goal_kg_per_day") val growthGoalKgPerDay: Double?,
    @SerialName("target_milk_litres_per_day") val targetMilkLitresPerDay: Double?
)

@Serializable
private data class IngredientRow(
    val id: String,
    @SerialName("farm_id") val farmId: String,
    val name: String,
    @SerialName("protein_pct") val proteinPct: Double,
    @SerialName("energy_mcal_kg") val energyMcalKg: Double,
    @SerialName("fiber_pct") val fiberPct: Double,
    val minerals: Map<String, Double>,
    @SerialName("feed_audiences") val feedAudiences: List<String> = listOf("GENERAL"),
    @SerialName("unit_of_measure") val unitOfMeasure: String,
    @SerialName("density_kg_per_litre") val densityKgPerLitre: Double? = null,
    @SerialName("stock_amount") val stockAmount: Double,
    val available: Boolean,
    @SerialName("source_note") val sourceNote: String = ""
)

@Serializable
private data class IngredientWrite(
    val id: String,
    @SerialName("farm_id") val farmId: String,
    val name: String,
    @SerialName("protein_pct") val proteinPct: Double,
    @SerialName("energy_mcal_kg") val energyMcalKg: Double,
    @SerialName("fiber_pct") val fiberPct: Double,
    val minerals: Map<String, Double>,
    @SerialName("feed_audiences") val feedAudiences: List<String>,
    @SerialName("unit_of_measure") val unitOfMeasure: String,
    @SerialName("density_kg_per_litre") val densityKgPerLitre: Double? = null,
    @SerialName("stock_amount") val stockAmount: Double,
    val available: Boolean,
    @SerialName("source_note") val sourceNote: String = ""
)

@Serializable
private data class FeedCatalogRow(
    val id: String,
    val name: String,
    @SerialName("protein_pct") val proteinPct: Double,
    @SerialName("energy_mcal_kg") val energyMcalKg: Double,
    @SerialName("fiber_pct") val fiberPct: Double,
    @SerialName("feed_audiences") val feedAudiences: List<String> = listOf("GENERAL"),
    @SerialName("unit_of_measure") val unitOfMeasure: String,
    @SerialName("density_kg_per_litre") val densityKgPerLitre: Double? = null,
    @SerialName("source_note") val sourceNote: String
)

@Serializable
private data class TargetRow(
    @SerialName("farm_id") val farmId: String,
    val category: String,
    @SerialName("production_stage") val productionStage: String,
    @SerialName("protein_min_pct") val proteinMinPct: Double,
    @SerialName("protein_max_pct") val proteinMaxPct: Double? = null,
    @SerialName("energy_min_mcal_kg") val energyMinMcalKg: Double,
    @SerialName("energy_max_mcal_kg") val energyMaxMcalKg: Double? = null,
    @SerialName("fiber_min_pct") val fiberMinPct: Double,
    @SerialName("fiber_max_pct") val fiberMaxPct: Double,
    @SerialName("calcium_min_pct") val calciumMinPct: Double? = null,
    @SerialName("calcium_max_pct") val calciumMaxPct: Double? = null,
    val source: String
)

@Serializable
private data class TargetWrite(
    @SerialName("farm_id") val farmId: String,
    val category: String,
    @SerialName("production_stage") val productionStage: String,
    @SerialName("protein_min_pct") val proteinMinPct: Double,
    @SerialName("protein_max_pct") val proteinMaxPct: Double? = null,
    @SerialName("energy_min_mcal_kg") val energyMinMcalKg: Double,
    @SerialName("energy_max_mcal_kg") val energyMaxMcalKg: Double? = null,
    @SerialName("fiber_min_pct") val fiberMinPct: Double,
    @SerialName("fiber_max_pct") val fiberMaxPct: Double,
    @SerialName("calcium_min_pct") val calciumMinPct: Double? = null,
    @SerialName("calcium_max_pct") val calciumMaxPct: Double? = null,
    val source: String
)
@Serializable
private data class FormulationRow(
    val id: String,
    @SerialName("farm_id") val farmId: String,
    @SerialName("livestock_group_id") val livestockGroupId: String?,
    val name: String,
    @SerialName("batch_kg") val batchKg: Double,
    @SerialName("protein_pct") val proteinPct: Double,
    @SerialName("energy_mcal_kg") val energyMcalKg: Double,
    @SerialName("fiber_pct") val fiberPct: Double,
    @SerialName("result_status") val resultStatus: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("program_days") val programDays: Int = 1,
    @SerialName("remaining_days") val remainingDays: Int = 0,
    @SerialName("feeding_time") val feedingTime: String = "06:00:00",
    @SerialName("start_date") val startDate: String = "",
    @SerialName("program_status") val programStatus: String = "PAUSED",
    @SerialName("pause_reason") val pauseReason: String = "",
    @SerialName("mix_per_cow_kg") val mixPerCowKg: Double? = null,
    @SerialName("feedings_per_day") val feedingsPerDay: Int = 1,
    @SerialName("head_count_at_save") val headCountAtSave: Int? = null
)

@Serializable
private data class SaveFeedProgramRpc(
    @SerialName("p_id") val id: String,
    @SerialName("p_farm_id") val farmId: String,
    @SerialName("p_livestock_group_id") val livestockGroupId: String?,
    @SerialName("p_name") val name: String,
    @SerialName("p_batch_kg") val batchKg: Double,
    @SerialName("p_protein_pct") val proteinPct: Double,
    @SerialName("p_energy_mcal_kg") val energyMcalKg: Double,
    @SerialName("p_fiber_pct") val fiberPct: Double,
    @SerialName("p_result_status") val resultStatus: String,
    @SerialName("p_program_days") val programDays: Int,
    @SerialName("p_mix_per_cow_kg") val mixPerCowKg: Double,
    @SerialName("p_feedings_per_day") val feedingsPerDay: Int,
    @SerialName("p_head_count_at_save") val headCountAtSave: Int,
    @SerialName("p_feeding_time") val feedingTime: String,
    @SerialName("p_start_date") val startDate: String,
    @SerialName("p_lines") val lines: List<SaveFeedPlanLineRpc>
)

@Serializable
private data class UpdateDailyFeedProgramSettingsRpc(
    @SerialName("p_formulation_id") val formulationId: String,
    @SerialName("p_farm_id") val farmId: String,
    @SerialName("p_mix_per_cow_kg") val mixPerCowKg: Double,
    @SerialName("p_feedings_per_day") val feedingsPerDay: Int,
    @SerialName("p_head_count_at_save") val headCountAtSave: Int
)

@Serializable
private data class DeleteLivestockGroupRpc(
    @SerialName("p_group_id") val groupId: String,
    @SerialName("p_farm_id") val farmId: String
)

@Serializable
private data class ResumeFeedProgramRpc(
    @SerialName("p_formulation_id") val formulationId: String,
    @SerialName("p_farm_id") val farmId: String
)

@Serializable
private data class SaveFeedPlanLineRpc(
    @SerialName("ingredient_id") val ingredientId: String,
    @SerialName("ingredient_name") val ingredientName: String,
    @SerialName("quantity_kg") val quantityKg: Double,
    @SerialName("quantity_amount") val quantityAmount: Double,
    @SerialName("quantity_unit") val quantityUnit: String
)

@Serializable
private data class FormulationLineRow(
    @SerialName("ingredient_id") val ingredientId: String?,
    @SerialName("ingredient_name") val ingredientName: String,
    @SerialName("quantity_kg") val quantityKg: Double,
    @SerialName("quantity_amount") val quantityAmount: Double,
    @SerialName("quantity_unit") val quantityUnit: String
)

@Serializable
private data class MilkProductionRow(
    val id: String,
    @SerialName("farm_id") val farmId: String,
    @SerialName("livestock_group_id") val livestockGroupId: String,
    @SerialName("record_date") val recordDate: String,
    @SerialName("total_litres") val totalLitres: Double,
    @SerialName("cows_milked") val cowsMilked: Int
)

@Serializable
private data class MilkProductionWrite(
    val id: String,
    @SerialName("farm_id") val farmId: String,
    @SerialName("livestock_group_id") val animalGroupId: String,
    @SerialName("record_date") val recordDate: String,
    @SerialName("total_litres") val totalLitres: Double,
    @SerialName("cows_milked") val cowsMilked: Int
)

@Serializable
private data class DailyFeedDeductionRow(
    @SerialName("farm_id") val farmId: String,
    @SerialName("formulation_id") val formulationId: String,
    @SerialName("feed_date") val feedDate: String
)

@Serializable
private data class MarkFeedingEventRpc(
    @SerialName("p_idempotency_key") val idempotencyKey: String,
    @SerialName("p_farm_id") val farmId: String,
    @SerialName("p_livestock_group_id") val livestockGroupId: String,
    @SerialName("p_feed_date") val feedDate: String,
    @SerialName("p_session") val session: String,
    @SerialName("p_quantities") val quantities: List<QuantityWrite>
)

@Serializable
private data class QuantityWrite(
    @SerialName("ingredient_id") val ingredientId: String,
    @SerialName("ingredient_name") val ingredientName: String,
    @SerialName("quantity_amount") val quantityAmount: Double,
    @SerialName("quantity_unit") val quantityUnit: String
)

@Serializable
private data class FeedingEventRpcResult(
    val status: String,
    @SerialName("feed_name") val feedName: String? = null,
    val available: Double? = null,
    val required: Double? = null,
    val unit: String? = null,
    val message: String? = null
)

@Serializable
private data class UndoFeedingEventRpc(
    @SerialName("p_idempotency_key") val idempotencyKey: String,
    @SerialName("p_farm_id") val farmId: String
)

@Serializable
private data class UndoFeedingEventRpcResult(val restored: Boolean)

