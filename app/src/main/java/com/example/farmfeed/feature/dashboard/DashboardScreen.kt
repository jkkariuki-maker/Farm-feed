package com.example.farmfeed.feature.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.farmfeed.domain.model.AnimalCategory
import com.example.farmfeed.domain.model.AnimalGroup
import com.example.farmfeed.domain.model.DailyFeedDeduction
import com.example.farmfeed.domain.model.Ingredient
import com.example.farmfeed.domain.model.MilkProductionRecord
import com.example.farmfeed.domain.model.SavedFormulation
import com.example.farmfeed.domain.usecase.FeedStockForecast
import com.example.farmfeed.domain.usecase.CalculateDailyFeedingSheet
import com.example.farmfeed.domain.usecase.DailyFeedingSheetResult
import com.example.farmfeed.navigation.AppDestination
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DashboardScreen(
    modifier: Modifier,
    animals: List<AnimalGroup>,
    ingredients: List<Ingredient>,
    milkProduction: List<MilkProductionRecord>,
    history: List<SavedFormulation>,
    farmLocation: String,
    deductions: List<DailyFeedDeduction>,
    stockForecasts: List<FeedStockForecast>,
    lowStockThresholdDays: Int,
    navigate: (AppDestination) -> Unit
) {
    val today = LocalDate.now()
    val todayString = today.toString()
    val todayLitres = milkProduction.filter { it.recordDate == todayString }.sumOf { it.totalLitres }
    val lactatingGroups = animals.filter { it.category == AnimalCategory.DAIRY_CATTLE && it.stage.contains("lactat", true) }
    val milkTarget = lactatingGroups.sumOf { it.targetMilkLitresPerDay ?: 0.0 }
    val headCount = animals.sumOf { it.headCount }
    val activePrograms = history.count { it.programStatus == "ACTIVE" && it.remainingDays > 0 }
    val lowStockIds = stockForecasts.filter { it.isRunningLow }.mapTo(mutableSetOf()) { it.ingredientId }
    val lowStock = ingredients.filter { it.id in lowStockIds }
    val trendDates = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val trendValues = trendDates.map { date -> milkProduction.filter { it.recordDate == date.toString() }.sumOf { it.totalLitres } }
    val trendLabels = trendDates.map { it.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)) }
    val dateLabel = today.format(DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.ENGLISH))

    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    listOf(farmLocation.ifBlank { "Farm location not set" }, dateLabel).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            ElevatedCard(shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Milk today", style = MaterialTheme.typography.titleLarge)
                            Text("Your recorded dairy production", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { navigate(AppDestination.Production) }) { Text("Open →") }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${"%.1f".format(todayLitres)} L", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                        if (milkTarget > 0) Text("of ${"%.1f".format(milkTarget)} L target", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (milkTarget > 0) {
                        LinearProgressIndicator(
                            progress = { (todayLitres / milkTarget).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text("${"%.0f".format(todayLitres / milkTarget * 100)}% of the combined group target", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text("Add milk targets to lactating groups to see progress here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                    Text("Last 7 days", style = MaterialTheme.typography.titleSmall)
                    if (trendValues.any { it > 0 }) {
                        MilkTrendChart(trendValues, trendLabels)
                    } else {
                        Text("Milk records will appear in this trend.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("What are you doing now?", style = MaterialTheme.typography.titleLarge)
                Surface(
                    onClick = { navigate(AppDestination.Production) },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("♙", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimary)
                        Column(Modifier.weight(1f)) {
                            Text("Record milk", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary)
                            Text("Morning or evening milking", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimary)
                        }
                        Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAction("▣", "Feed animals", Modifier.weight(1f)) { navigate(AppDestination.Formulate) }
                    QuickAction("＋", "Add animal", Modifier.weight(1f)) { navigate(AppDestination.Livestock) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAction("♧", "Add group", Modifier.weight(1f)) { navigate(AppDestination.Livestock) }
                    QuickAction("⌑", "Update pantry", Modifier.weight(1f)) { navigate(AppDestination.Ingredients) }
                }
            }
        }

        item {
            ElevatedCard(shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Your farm", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { navigate(AppDestination.Livestock) }) { Text("Details →") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryLink(headCount.toString(), "animals", "${animals.size} groups", Modifier.weight(1f)) { navigate(AppDestination.Livestock) }
                        SummaryLink(activePrograms.toString(), "feed plans", "active", Modifier.weight(1f)) { navigate(AppDestination.History) }
                        SummaryLink("${"%.0f".format(todayLitres)} L", "milk today", "production", Modifier.weight(1f)) { navigate(AppDestination.Production) }
                    }
                }
            }
        }

        val setupTasks = listOf(
            Triple("Create your first group", animals.isNotEmpty(), AppDestination.Livestock),
            Triple("Add animals to your group", headCount > 0, AppDestination.Livestock),
            Triple("Set a feeding plan", activePrograms > 0, AppDestination.Formulate),
            Triple("Record your first milk", milkProduction.isNotEmpty(), AppDestination.Production)
        )
        item {
            ElevatedCard(shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Get your farm set up", style = MaterialTheme.typography.titleMedium)
                        Text("${setupTasks.count { it.second }} of ${setupTasks.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LinearProgressIndicator(
                        progress = { setupTasks.count { it.second }.toFloat() / setupTasks.size },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary
                    )
                    setupTasks.filterNot { it.second }.forEach { (label, _, target) ->
                        Surface(onClick = { navigate(target) }, color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("○", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (setupTasks.all { it.second }) Text("Your farm basics are set up.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Feeding programs", style = MaterialTheme.typography.titleLarge)
                    Text("Daily amounts for each animal group", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { navigate(AppDestination.History) }) { Text("View all →") }
            }
        }
        val visiblePrograms = history.filter {
            it.remainingDays > 0 && it.programStatus in setOf("ACTIVE", "PAUSED_LOW_STOCK") && it.result.animalGroupId.isNotBlank()
        }.sortedBy { it.feedingTime }
        if (visiblePrograms.isEmpty()) {
            item {
                ElevatedCard(onClick = { navigate(AppDestination.Formulate) }, shape = MaterialTheme.shapes.large) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("No active feeding program yet.", style = MaterialTheme.typography.bodyMedium)
                        Text("Open Feed →", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        } else {
            items(visiblePrograms.take(3), key = { "program-${it.id}" }) { program ->
                val group = animals.firstOrNull { it.id == program.result.animalGroupId }
                val animalName = group?.name ?: program.animalName
                val sheet = CalculateDailyFeedingSheet.calculate(
                    program.result, ingredients, group?.headCount ?: program.headCountAtSave ?: 0,
                    program.mixPerCowKgPerDay, program.feedingsPerDay
                )
                val deductedToday = deductions.any { it.formulationId == program.id && it.feedDate == todayString }
                val time = runCatching { LocalTime.parse(program.feedingTime) }.getOrDefault(LocalTime.of(6, 0))
                val programStatus = when {
                    program.programStatus == "PAUSED_LOW_STOCK" -> "Paused · low pantry stock"
                    deductedToday -> "Pantry deducted today"
                    program.startDate > todayString -> "Starts ${program.startDate}"
                    time <= LocalTime.now() -> "Due · waiting for background sync"
                    else -> "Scheduled · ${program.feedingTime}"
                }
                ElevatedCard(onClick = { navigate(AppDestination.History) }, shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(animalName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(programStatus, style = MaterialTheme.typography.labelMedium, color = if (deductedToday) MaterialTheme.colorScheme.primary else if (program.programStatus == "PAUSED_LOW_STOCK") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when (sheet) {
                            is DailyFeedingSheetResult.Ready -> {
                                Text("${"%.1f".format(sheet.sheet.totalGroupKgPerDay)} kg/day · ${"%.1f".format(sheet.sheet.mixPerAnimalKgPerDay)} kg per head · ${program.remainingDays} days remaining", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(sheet.sheet.ingredients.take(3).joinToString(" · ") { "${it.name} ${"%.2f".format(it.groupAmountPerDay)} ${it.unit.shortLabel}/day" }, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            is DailyFeedingSheetResult.Invalid -> Text("Daily amount needed · set kg per animal in the saved feeding sheet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
                        }
                        if (program.pauseReason.isNotBlank()) Text(program.pauseReason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Animal groups", style = MaterialTheme.typography.titleLarge)
                    Text("Groups saved on your farm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { navigate(AppDestination.Livestock) }) { Text("Manage →") }
            }
        }
        if (animals.isEmpty()) {
            item {
                ElevatedCard(onClick = { navigate(AppDestination.Livestock) }, shape = MaterialTheme.shapes.large) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("No groups added yet. Add your first animal group.", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("＋", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        } else {
            items(animals, key = { "animal-${it.id}" }) { animal ->
                val plan = history.filter { it.result.animalGroupId == animal.id }.maxByOrNull { it.createdAt }
                ElevatedCard(onClick = { navigate(AppDestination.Livestock) }, shape = MaterialTheme.shapes.large) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(animal.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${animal.category.label} · ${animal.stage}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${animal.headCount} head${plan?.let { " · ${it.programStatus.lowercase().replace('_', ' ')} feed plan" } ?: " · no feed plan"}", style = MaterialTheme.typography.labelMedium, color = if (plan?.programStatus == "ACTIVE") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (lowStock.isNotEmpty()) {
            item {
                ElevatedCard(
                    onClick = { navigate(AppDestination.Ingredients) },
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("${lowStock.size} feeds running low", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                        Text(lowStock.take(4).joinToString(" · ") { ingredient ->
                            val days = stockForecasts.firstOrNull { it.ingredientId == ingredient.id }?.daysRemaining
                            "${ingredient.name} (${days?.let { "%.1f d".format(it) } ?: "low stock"})"
                        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Warn below $lowStockThresholdDays days", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                            Text("Open pantry →", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryLink(value: String, label: String, detail: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun QuickAction(symbol: String, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(symbol, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MilkTrendChart(values: List<Double>, labels: List<String>) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(92.dp)) {
        val maxValue = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0).toFloat()
        val horizontalPadding = 8.dp.toPx()
        val verticalPadding = 7.dp.toPx()
        val chartWidth = size.width - horizontalPadding * 2
        val chartHeight = size.height - verticalPadding * 2
        for (line in 0..2) {
            val y = verticalPadding + chartHeight * line / 2f
            drawLine(gridColor, Offset(horizontalPadding, y), Offset(size.width - horizontalPadding, y), strokeWidth = 1.dp.toPx())
        }
        val points = values.mapIndexed { index, value ->
            val x = horizontalPadding + chartWidth * index / (values.lastIndex.coerceAtLeast(1))
            val y = verticalPadding + chartHeight * (1f - (value.toFloat() / maxValue).coerceIn(0f, 1f))
            Offset(x, y)
        }
        if (points.size > 1) {
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(path, lineColor, style = Stroke(width = 3.dp.toPx()))
        }
        points.forEach { drawCircle(lineColor, radius = 3.5.dp.toPx(), center = it) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
