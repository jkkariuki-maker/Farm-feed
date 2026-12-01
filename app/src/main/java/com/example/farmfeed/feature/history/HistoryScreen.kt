package com.example.farmfeed.feature.history

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.farmfeed.domain.model.*
import com.example.farmfeed.domain.usecase.CalculateDailyFeedingSheet
import com.example.farmfeed.domain.usecase.DailyFeedingSheetResult
import com.example.farmfeed.domain.usecase.FeedStockForecast
import java.util.Locale

@Composable
fun HistoryScreen(
    modifier: Modifier,
    history: List<SavedFormulation>,
    animals: List<AnimalGroup>,
    ingredients: List<Ingredient>,
    stockForecasts: List<FeedStockForecast>,
    delete: (String) -> Unit,
    resume: (String) -> Unit,
    pause: (String) -> Unit,
    updateSettings: (String, Double, Int) -> Unit,
    onCreateFeedPlan: () -> Unit
) {
    var expandedId by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Saved feed plans", style = MaterialTheme.typography.headlineSmall)
                Text(history.size.toString(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (history.isEmpty()) item {
            ElevatedCard(shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("◷", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    Text("No saved plans yet", style = MaterialTheme.typography.titleMedium)
                    Text("Feed plans you save will appear here so you can find and reuse them.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = onCreateFeedPlan, modifier = Modifier.heightIn(min = 48.dp)) { Text("Create a feed plan") }
                }
            }
        }
        items(history.reversed(), key = { it.id }) { saved ->
            val expanded = expandedId == saved.id
            val animal = animals.firstOrNull { it.id == saved.result.animalGroupId }
            var perAnimalText by remember(saved.id, saved.mixPerCowKgPerDay) {
                mutableStateOf(saved.mixPerCowKgPerDay?.let { "%.1f".format(Locale.US, it) }.orEmpty())
            }
            var meals by remember(saved.id, saved.feedingsPerDay) { mutableIntStateOf(saved.feedingsPerDay.coerceIn(1, 3)) }
            val perAnimal = perAnimalText.toDoubleOrNull()
            val sheetResult = CalculateDailyFeedingSheet.calculate(
                recipe = saved.result,
                pantry = ingredients,
                animalCount = animal?.headCount ?: saved.headCountAtSave ?: 0,
                mixPerAnimalKgPerDay = perAnimal,
                feedingsPerDay = meals
            )
            ElevatedCard(onClick = { expandedId = if (expanded) null else saved.id }, shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(saved.animalName, style = MaterialTheme.typography.titleMedium)
                            Text("${saved.createdAt} · ${"%.1f".format(saved.result.batchKg)} kg mix · ${saved.remainingDays} days left", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (expanded) "⌃" else "⌄", color = MaterialTheme.colorScheme.primary)
                    }
                    if (expanded) {
                        HorizontalDivider()
                        Text("Daily feeding sheet", style = MaterialTheme.typography.titleLarge)
                        if (animal == null) {
                            Text("The linked animal group is no longer available. Recreate this plan for an active group.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        } else {
                            val headLabel = if (animal.category == AnimalCategory.DAIRY_CATTLE || animal.category == AnimalCategory.BEEF_CATTLE) "cows" else "animals"
                            Text("${animal.headCount} $headLabel · count comes from Animals", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Mix per ${if (headLabel == "cows") "cow" else "animal"}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                OutlinedButton(
                                    onClick = { perAnimal?.let { perAnimalText = "%.1f".format(Locale.US, (it - 0.1).coerceAtLeast(0.1)) } },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                    enabled = perAnimal != null && perAnimal > 0.1
                                ) { Text("−") }
                                OutlinedTextField(
                                    value = perAnimalText,
                                    onValueChange = { perAnimalText = it.filter { c -> c.isDigit() || c == '.' }.take(7) },
                                    label = { Text("kg / day") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.width(118.dp)
                                )
                                OutlinedButton(
                                    onClick = { perAnimal?.let { perAnimalText = "%.1f".format(Locale.US, it + 0.1) } },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                    enabled = perAnimal != null
                                ) { Text("+") }
                            }
                            Text("Choose meals per day", style = MaterialTheme.typography.bodyMedium)
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                (1..3).forEach { count ->
                                    SegmentedButton(selected = meals == count, onClick = { meals = count }, shape = SegmentedButtonDefaults.itemShape(count - 1, 3)) { Text("$count") }
                                }
                            }
                            Button(
                                onClick = { perAnimal?.let { updateSettings(saved.id, it, meals) } },
                                enabled = animal.headCount > 0 && perAnimal != null && perAnimal > 0,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) { Text("Save daily amount") }
                            when (val calc = sheetResult) {
                                is DailyFeedingSheetResult.Invalid -> Text(calc.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                                is DailyFeedingSheetResult.Ready -> {
                                    val sheet = calc.sheet
                                    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceVariant) {
                                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                            Text("${fmt(sheet.totalGroupKgPerDay)} kg / day", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                                            Text("For ${sheet.animalCount} ${if (headLabel == "cows") "cows" else "animals"}, about ${fmt(sheet.mixPerAnimalKgPerDay)} kg per head per day", style = MaterialTheme.typography.bodyMedium)
                                            Text(mealSummary(sheet.feedingsPerDay, sheet.totalGroupKgPerDay), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Text("Feed amounts per day", style = MaterialTheme.typography.titleMedium)
                                    sheet.ingredients.forEach { line ->
                                        Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(line.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                                Text("${fmt(line.groupAmountPerDay)} ${line.unit.shortLabel}/day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                            }
                                            Text("${fmt(line.amountPerAnimal)} ${line.unit.shortLabel}/head · ${fmt(line.amountPerFeeding)} ${line.unit.shortLabel} each feeding", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    val planForecasts = sheet.ingredients.mapNotNull { line ->
                                        stockForecasts.firstOrNull { it.ingredientId == line.ingredientId && it.daysRemaining != null }
                                            ?.let { line.name to it.daysRemaining!! }
                                    }
                                    if (planForecasts.isNotEmpty()) {
                                        val first = planForecasts.minBy { it.second }
                                        Text("Pantry covers about ${"%.1f".format(first.second)} days at current daily use. ${first.first} runs out first.", style = MaterialTheme.typography.bodyMedium, color = if (first.second < 3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        Text("Pantry coverage will appear when this plan is active and stock use can be calculated.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    val shareText = buildString {
                                        appendLine("Farmfeed · Daily feeding sheet")
                                        appendLine("${animal.name} · ${animal.headCount} $headLabel")
                                        appendLine("${fmt(sheet.totalGroupKgPerDay)} kg total per day · ${fmt(sheet.mixPerAnimalKgPerDay)} kg per head")
                                        appendLine(mealSummary(sheet.feedingsPerDay, sheet.totalGroupKgPerDay))
                                        sheet.ingredients.forEach { appendLine("${it.name}: ${fmt(it.groupAmountPerDay)} ${it.unit.shortLabel}/day; ${fmt(it.amountPerAnimal)} ${it.unit.shortLabel}/head; ${fmt(it.amountPerFeeding)} ${it.unit.shortLabel}/feeding") }
                                        planForecasts.minByOrNull { it.second }?.let { appendLine("Pantry: about ${"%.1f".format(it.second)} days; ${it.first} runs out first.") }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val intent = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, shareText) }
                                            context.startActivity(Intent.createChooser(intent, "Share feeding sheet"))
                                        },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) { Text("Share feeding sheet") }
                                }
                            }
                        }
                        if (saved.pauseReason.isNotBlank()) Text(saved.pauseReason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            when (saved.programStatus) {
                                "ACTIVE" -> TextButton(onClick = { pause(saved.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Pause deductions") }
                                "PAUSED_LOW_STOCK", "PAUSED", "PAUSED_NEEDS_DAILY_AMOUNT" -> if (saved.remainingDays > 0 && saved.mixPerCowKgPerDay != null) TextButton(onClick = { resume(saved.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Resume tomorrow") }
                            }
                            TextButton(onClick = { delete(saved.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete plan", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
}

private fun fmt(value: Double) = "%.2f".format(Locale.US, value)

private fun mealSummary(count: Int, totalKg: Double): String {
    val each = totalKg / count
    val labels = when (count) {
        1 -> "one feeding"
        2 -> "morning and evening"
        else -> "morning, noon and evening"
    }
    return "Split across $labels · about ${fmt(each)} kg group mix each feeding"
}
