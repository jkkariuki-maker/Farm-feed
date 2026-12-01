package com.example.farmfeed.feature.formulation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import com.example.farmfeed.domain.model.*
import com.example.farmfeed.domain.usecase.BlendRecipeNutrients
import com.example.farmfeed.domain.usecase.CheckRationNutrition
import com.example.farmfeed.domain.usecase.CalculateFeedStockDays
import com.example.farmfeed.domain.usecase.NutrientAssessment
import com.example.farmfeed.domain.usecase.NutrientStatus
import com.example.farmfeed.domain.usecase.NutrientType
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.launch

private fun AnimalGroup.feedAudience(): FeedAudience = when {
    stage.contains("calf", ignoreCase = true) -> FeedAudience.CALVES
    category == AnimalCategory.DAIRY_CATTLE -> FeedAudience.DAIRY_COWS
    category == AnimalCategory.BEEF_CATTLE -> FeedAudience.BEEF_COWS
    else -> FeedAudience.GENERAL
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormulationScreen(modifier: Modifier, animals: List<AnimalGroup>, ingredients: List<Ingredient>, targets: List<NutrientTarget>, milkProduction: List<MilkProductionRecord>, history: List<SavedFormulation>, animalId: String, batch: String, notUsedFeeds: List<String>, programDays: String, feedingTime: String, mixPerAnimalKgPerDay: String, feedingsPerDay: Int, selectAnimal: (String) -> Unit, generate: (Set<String>) -> Boolean, setProgramDays: (String) -> Unit, setFeedingTime: (String) -> Unit, setMixPerAnimalKgPerDay: (String) -> Unit, setFeedingsPerDay: (Int) -> Unit, result: RationResult?, applySuggestion: () -> Unit, markingFed: Boolean, markAsFed: ((FeedingOperationResult) -> Unit) -> Unit, undoFeeding: (String, (Boolean) -> Unit) -> Unit, save: () -> Unit) {
    val animal = animals.firstOrNull { it.id == animalId }
    val target = animal?.let { a -> targets.firstOrNull { it.category == a.category && it.stage == a.stage } }
    val audience = animal?.feedAudience()
    val latestMilk = animal?.let { group -> milkProduction.filter { it.animalGroupId == group.id }.maxByOrNull { it.recordDate } }
    val eligible = ingredients.filter { it.available && it.stockAmount > 0 && (FeedAudience.GENERAL in it.audiences || audience == null || audience in it.audiences) }
    var showResults by remember(animalId) { mutableStateOf(false) }
    var selectedFeedIds by remember(animalId, eligible.map { it.id }) { mutableStateOf(emptySet<String>()) }
    var showAllFeeds by remember(animalId) { mutableStateOf(false) }
    val batchKg = batch.toDoubleOrNull() ?: 0.0
    val mixKg = result?.lines?.sumOf { it.quantityKg } ?: 0.0
    val missingLiquidDensity = result?.lines?.any { it.unit == FeedUnit.LITRE && it.quantityAmount > 0 && it.quantityKg <= 0 } == true
    val pantrySufficient = result?.lines?.all { line ->
        (ingredients.firstOrNull { it.id == line.ingredientId }?.stockAmount ?: 0.0) + 0.0001 >= line.quantityAmount
    } == true
    val canCalculate = animal != null && result != null && result.lines.isNotEmpty() && !missingLiquidDensity && batchKg > 0 && abs(mixKg - batchKg) <= 0.05
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    Box(modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StepLabel("1", "Group", animal != null)
                StepLabel("2", "Feeds", selectedFeedIds.isNotEmpty())
                StepLabel("3", "Review", showResults)
            }
        }
        item { ElevatedCard(shape = MaterialTheme.shapes.large) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Who are you feeding?", style = MaterialTheme.typography.titleMedium)
            var open by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = !open }) {
                OutlinedTextField(animal?.let { "${it.name} · ${it.stage}" } ?: "Select animal", {}, readOnly = true, label = { Text("Animal group") }, modifier = Modifier.menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth())
                ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) { animals.forEach { a -> DropdownMenuItem(text = { Text("${a.category.emoji} ${a.name} · ${a.stage}") }, onClick = { selectAnimal(a.id); open = false }) } }
            }
            if (animal != null) Text("${animal.headCount} head · ${animal.weightKg.toInt()} kg average · feeds for ${audience?.label?.lowercase()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (animal?.category == AnimalCategory.DAIRY_CATTLE) {
                ElevatedCard(colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Milk production", style = MaterialTheme.typography.titleSmall)
                        val goal = animal.targetMilkLitresPerDay
                        Text(
                            when {
                                latestMilk != null && goal != null -> "Latest: ${"%.1f".format(latestMilk.totalLitres)} L/day (${"%.1f".format(latestMilk.totalLitres / latestMilk.cowsMilked)} L/cow) · group goal ${"%.1f".format(goal)} L/day"
                                latestMilk != null -> "Latest: ${"%.1f".format(latestMilk.totalLitres)} L/day · record a group goal in Livestock to compare."
                                goal != null -> "Group goal: ${"%.1f".format(goal)} L/day · record milk in Dairy production to compare."
                                else -> "Record milk production and a group goal to compare output with this feed plan."
                            }, style = MaterialTheme.typography.bodySmall
                        )
                        Text("A ration estimate cannot predict milk yield alone. Forage quality, clean water, minerals, health and lactation stage also matter.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text("Farmfeed will estimate a batch from feeds currently in stock. Review the recipe before saving.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } } }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Pick feeds from your pantry", style = MaterialTheme.typography.titleMedium)
                Text("${selectedFeedIds.size} selected", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (eligible.isEmpty()) item { Text("No matching feeds are in stock. Add stock in Pantry or check the feed group.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(if (showAllFeeds) eligible.size else eligible.size.coerceAtMost(5)) { index ->
            val item = eligible[index]
            val selected = item.id in selectedFeedIds
            ElevatedCard(onClick = {
                selectedFeedIds = if (selected) selectedFeedIds - item.id else selectedFeedIds + item.id
                showResults = false
            }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = CardDefaults.elevatedCardColors(containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(item.name, style = MaterialTheme.typography.titleSmall)
                        Text("In pantry: ${"%.1f".format(item.stockAmount)} ${item.unit.shortLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(if (selected) "✓" else "+", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (eligible.size > 5) item {
            OutlinedButton(onClick = { showAllFeeds = !showAllFeeds }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showAllFeeds) "Show fewer feeds" else "Show ${eligible.size - 5} more feeds")
            }
        }
        item { ElevatedCard(shape = MaterialTheme.shapes.large) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(if (batchKg > 0) "Suggested batch · ${"%.1f".format(batchKg)} kg" else "Generate a pantry-based batch", style = MaterialTheme.typography.titleSmall)
            Text("This is a mix batch for the selected group. Choose how many days it should cover; the app will divide its ingredients into a daily group amount.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { showResults = generate(selectedFeedIds) }, enabled = animal != null && selectedFeedIds.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Estimate batch from pantry") }
            if (batchKg > 0 && !canCalculate) Text("The current mix cannot be analyzed. Check that the selected feeds have usable values.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } } }
        if (showResults && result != null) item { ElevatedCard(shape = MaterialTheme.shapes.large) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Suggested batch · ${"%.1f".format(result.batchKg)} kg", style = MaterialTheme.typography.titleLarge)
            Text("Mix these amounts once:", style = MaterialTheme.typography.bodyMedium)
            result.lines.forEach { line ->
                Text("${line.ingredientName} · ${"%.1f".format(line.quantityAmount)} ${line.unit.shortLabel} in batch", style = MaterialTheme.typography.bodySmall)
            }
            if (notUsedFeeds.isNotEmpty()) Text("Not included because values or liquid density are missing: ${notUsedFeeds.joinToString()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val nutrition = CheckRationNutrition.evaluate(BlendRecipeNutrients.calculate(result, ingredients), target)
            NutritionReviewCard(nutrition, target != null, applySuggestion)
            StockDurationCard(result, ingredients, history, animal, mixPerAnimalKgPerDay, feedingsPerDay)
            HorizontalDivider()
            Text("Daily feeding program", style = MaterialTheme.typography.titleMedium)
            Text("Enter the amount each animal receives per day. Farmfeed uses the group count and recipe proportions to make whole-group and per-feeding instructions. Nutrition targets do not contain a reliable as-fed intake default, so no amount is prefilled.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = mixPerAnimalKgPerDay,
                onValueChange = setMixPerAnimalKgPerDay,
                label = { Text("Mix per ${if (animal?.category in setOf(AnimalCategory.DAIRY_CATTLE, AnimalCategory.BEEF_CATTLE)) "cow" else "animal"} per day") },
                suffix = { Text("kg") },
                supportingText = { Text("As-fed amount · required before saving") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )
            Text("Meals per day", style = MaterialTheme.typography.bodyMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                (1..3).forEach { count ->
                    SegmentedButton(selected = feedingsPerDay == count, onClick = { setFeedingsPerDay(count) }, shape = SegmentedButtonDefaults.itemShape(count - 1, 3)) { Text("$count") }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 380.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(programDays, setProgramDays, label = { Text("Batch covers") }, suffix = { Text("days") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(feedingTime, setFeedingTime, label = { Text("Feed / deduction time") }, supportingText = { Text("24-hour HH:mm") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii), modifier = Modifier.fillMaxWidth(), singleLine = true)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(programDays, setProgramDays, label = { Text("Batch covers") }, suffix = { Text("days") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(feedingTime, setFeedingTime, label = { Text("Feed / deduction time") }, supportingText = { Text("24-hour HH:mm") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii), modifier = Modifier.weight(1f), singleLine = true)
                    }
                }
            }
            Text("Starts at the next scheduled time. The app schedules stock updates; it cannot confirm that feeding took place or prescribe exact animal intake.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val feasible = result.status == ResultStatus.ESTIMATE_MEETS_LISTED_TARGETS
            Text(when {
                feasible -> "Within listed starter targets. Verify feed values before use."
                target == null -> "No nutrient target is set for this stage."
                result.status == ResultStatus.INCOMPLETE -> "Complete the mix and ingredient amounts."
                else -> "One or more nutrient checks are outside target."
            }, color = if (feasible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            if (animal?.category == AnimalCategory.DAIRY_CATTLE) Text("For milk production, prioritize consistent good-quality forage, clean water and the correct dairy mineral mix. Change feed gradually and seek local livestock advice before major ration changes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("The app will save the program now and deduct its daily group amount from Pantry on its schedule.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!pantrySufficient) Text("Pantry stock is too low for this mix. Reduce the amounts or update Pantry before saving.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            OutlinedButton(
                onClick = {
                    markAsFed { operation -> scope.launch {
                        when (operation) {
                            is FeedingOperationResult.Applied -> {
                                val snackbar = snackbarHostState.showSnackbar("Marked fed · Pantry stock deducted", actionLabel = "Undo", withDismissAction = true, duration = SnackbarDuration.Long)
                                if (snackbar == SnackbarResult.ActionPerformed) undoFeeding(operation.event.id) { restored ->
                                    scope.launch { snackbarHostState.showSnackbar(if (restored) "Undo complete · Pantry restored" else "This feeding was already undone", withDismissAction = true) }
                                }
                            }
                            FeedingOperationResult.AlreadyRecorded -> snackbarHostState.showSnackbar("This group and feeding session are already recorded.", withDismissAction = true)
                            is FeedingOperationResult.InsufficientStock -> snackbarHostState.showSnackbar("Not enough ${operation.feedName}: ${"%.1f".format(operation.available)} ${operation.unit.shortLabel} available; ${"%.1f".format(operation.required)} needed. Nothing was deducted.", withDismissAction = true)
                            is FeedingOperationResult.Failed -> snackbarHostState.showSnackbar(operation.message, withDismissAction = true)
                        }
                    } }
                },
                enabled = canCalculate && !markingFed,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (markingFed) "Recording feeding…" else "Mark this batch as fed") }
            if (!missingLiquidDensity && pantrySufficient && !markingFed && abs(result.lines.sumOf { it.quantityKg } - result.batchKg) <= 0.05) Button(onClick = save, modifier = Modifier.fillMaxWidth()) { Text("Save feeding program") }
        } } }
    }
    SnackbarHost(snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun StepLabel(number: String, label: String, complete: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = if (complete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(24.dp)) {
            Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                Text(if (complete) "✓" else number, style = MaterialTheme.typography.labelMedium, color = if (complete) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun NutritionReviewCard(review: com.example.farmfeed.domain.usecase.NutritionReview, hasTarget: Boolean, applySuggestion: () -> Unit) {
    ElevatedCard(shape = MaterialTheme.shapes.large, colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Nutrition check", style = MaterialTheme.typography.titleMedium)
            Text("${review.targetsMet} of ${review.targetsCount} targets met", style = MaterialTheme.typography.titleSmall)
            if (!hasTarget) Text("No nutrition target is saved for this animal stage. Add one in Livestock to compare the recipe.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else if (review.hasMissing) Text("Some values are unavailable. Add feed nutrient values and target ranges to complete every check.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            review.assessments.forEach { NutrientRangeRow(it) }
            if (hasTarget && review.hasActionableOutOfRange) {
                OutlinedButton(onClick = applySuggestion, modifier = Modifier.fillMaxWidth()) { Text("Apply suggestion") }
                Text("The suggestion keeps batch size fixed, uses only feeds already in this recipe, and stays within their pantry stock.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NutrientRangeRow(item: NutrientAssessment) {
    val statusColor = when (item.status) {
        NutrientStatus.ON_TARGET -> MaterialTheme.colorScheme.primary
        NutrientStatus.SLIGHTLY_LOW, NutrientStatus.SLIGHTLY_HIGH -> androidx.compose.ui.graphics.Color(0xFFF2C94C)
        NutrientStatus.OFF_TARGET -> MaterialTheme.colorScheme.error
        NutrientStatus.MISSING_DATA -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val value = item.value
    val rangeText = when {
        item.minimum != null && item.maximum != null -> "${formatNutrient(item.minimum)}–${formatNutrient(item.maximum)} ${item.nutrient.unit}"
        item.minimum != null -> "≥ ${formatNutrient(item.minimum)} ${item.nutrient.unit}"
        item.maximum != null -> "≤ ${formatNutrient(item.maximum)} ${item.nutrient.unit}"
        else -> "Target not set"
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(item.nutrient.label, style = MaterialTheme.typography.bodyMedium)
            Text(value?.let { "${formatNutrient(it)} ${item.nutrient.unit}" } ?: "—", style = MaterialTheme.typography.labelMedium)
        }
        NutrientRangeBar(item, statusColor)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(rangeText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(item.status.label, style = MaterialTheme.typography.labelSmall, color = statusColor)
        }
    }
}

@Composable
private fun NutrientRangeBar(item: NutrientAssessment, markerColor: androidx.compose.ui.graphics.Color) {
    val value = item.value ?: return
    val low = item.minimum
    val high = item.maximum
    val dataMin = minOf(value, low ?: value, high ?: value)
    val dataMax = maxOf(value, low ?: value, high ?: value)
    val span = max((dataMax - dataMin) * 0.2, max(max(kotlin.math.abs(dataMin), kotlin.math.abs(dataMax)) * 0.1, 0.5))
    val minScale = dataMin - span
    val maxScale = dataMax + span
    val width = (maxScale - minScale).coerceAtLeast(0.0001)
    val marker = ((value - minScale) / width).toFloat().coerceIn(0f, 1f)
    val rangeStart = low?.let { ((it - minScale) / width).toFloat().coerceIn(0f, 1f) } ?: 0f
    val rangeEnd = high?.let { ((it - minScale) / width).toFloat().coerceIn(0f, 1f) } ?: 1f
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val targetColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        val centerY = size.height / 2
        val stroke = 6.dp.toPx()
        drawLine(trackColor, Offset(0f, centerY), Offset(size.width, centerY), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(targetColor, Offset(size.width * rangeStart, centerY), Offset(size.width * rangeEnd, centerY), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(markerColor, radius = 7.dp.toPx(), center = Offset(size.width * marker, centerY))
    }
}

@Composable
private fun StockDurationCard(result: RationResult, ingredients: List<Ingredient>, history: List<SavedFormulation>, animal: AnimalGroup?, mixPerAnimal: String, feedingsPerDay: Int) {
    val draft = SavedFormulation(
        id = "nutrition-review-draft",
        animalName = "Draft recipe",
        createdAt = "preview",
        result = result,
        programDays = 90,
        remainingDays = 90,
        programStatus = "ACTIVE",
        mixPerCowKgPerDay = mixPerAnimal.toDoubleOrNull(),
        feedingsPerDay = feedingsPerDay,
        headCountAtSave = animal?.headCount
    )
    val forecasts = CalculateFeedStockDays.calculate(ingredients, history.filterNot { it.id == draft.id } + draft, 14, listOfNotNull(animal))
        .associateBy { it.ingredientId }
    val affected = result.lines.mapNotNull { line -> forecasts[line.ingredientId]?.daysRemaining?.let { line to it } }
    val limiting = affected.minByOrNull { it.second }
    ElevatedCard(shape = MaterialTheme.shapes.large, colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Pantry duration", style = MaterialTheme.typography.titleMedium)
            if (limiting == null) Text("Enter the daily amount per animal to estimate pantry duration.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                Text("Pantry covers about ${"%.1f".format(limiting.second)} days at this group's daily amount.", style = MaterialTheme.typography.bodyMedium)
                Text("First to run out: ${limiting.first.ingredientName} (${"%.1f".format(limiting.second)} days).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun formatNutrient(value: Double) = "%.2f".format(value).trimEnd('0').trimEnd('.')

